package com.example.Pointage_Cleanic.paie;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.PeriodePaie;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Grille des salaires datée (lot 1 / 1f), sécurité active : création avec une première version,
 * versions datées (1er d'un mois, jamais passée, mois verrouillé par un bulletin validé, doublon,
 * motif), annulation d'une version future seulement, {@code PUT} sans rémunération et sous verrou
 * optimiste, niveaux (versions SAISIE + SALAIRES, annulation VALIDATION, désactivation TOUT),
 * désactivation motivée refusée si la grille est utilisée, recherche côté serveur, audit masqué.
 */
class GrilleDateeIT extends SecuriteITBase {

    private static final String PREFIXE = "GDIT-";
    private static final String URL = "/api/paie/grille-salariale";

    @Autowired private Clock clock;

    private String tout;
    private YearMonth courant;

    @BeforeEach
    void preparer() {
        nettoyer();
        courant = YearMonth.now(clock);
        tout = jetonCompte("tout.grille-it@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.TOUT),
                EnumSet.of(DroitSensible.SALAIRES));
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + PREFIXE)), CategorieProfessionnelle.class);
        mongoTemplate.remove(new Query(Criteria.where("matricule").regex("^" + PREFIXE)), BulletinPaie.class);
        mongoTemplate.remove(new Query(Criteria.where("matricule").regex("^" + PREFIXE)), DossierEmploye.class);
    }

    @Test
    void creation_puis_versions_datees_et_annulation() throws Exception {
        MockHttpServletResponse cree = envoyer(post(URL), tout,
                Map.of("code", PREFIXE + "C1", "libelle", "Cadre", "salaireBase", 300_000));
        assertThat(cree.getStatus()).as(corps(cree)).isEqualTo(201);
        JsonNode g = json(cree);
        String id = g.get("id").asText();
        assertThat(g.get("versions")).hasSize(1);
        LocalDate premiere = LocalDate.parse(g.get("versions").get(0).get("dateEffet").asText());
        assertThat(premiere).as("mois courant, ou le suivant s'il a un bulletin validé")
                .isIn(courant.atDay(1), courant.plusMonths(1).atDay(1));
        assertThat(g.get("actif").asBoolean()).isTrue();

        LocalDate dans2Mois = courant.plusMonths(2).atDay(1);
        assertThat(version(id, courant.minusMonths(1).atDay(1), 1, "Hausse rétroactive refusée"))
                .as("mois passé").isEqualTo(422);
        assertThat(version(id, courant.plusMonths(1).atDay(15), 1, "Pas le premier du mois"))
                .as("pas un 1er").isEqualTo(422);
        assertThat(version(id, dans2Mois, 1, "court")).as("motif < 10").isEqualTo(400);
        assertThat(version(id, dans2Mois, 350_000, "Revalorisation annuelle")).isEqualTo(201);
        assertThat(version(id, dans2Mois, 360_000, "Deuxième version même date")).as("doublon").isEqualTo(409);

        JsonNode lu = json(mockMvc.perform(avec(get(URL + "/{id}", id), tout)).andReturn().getResponse());
        assertThat(lu.get("prochaineDateEffet").asText()).isEqualTo(dans2Mois.toString());
        JsonNode futur = json(mockMvc.perform(avec(get(URL + "/{id}", id).param("date", dans2Mois.toString()), tout))
                .andReturn().getResponse());
        assertThat(futur.get("salaireBase").asLong()).as("lecture à une date").isEqualTo(350_000);

        assertThat(annuler(id, 2, "Revalorisation reportée", tout).getStatus()).isEqualTo(200);
        assertThat(annuler(id, 2, "Revalorisation reportée", tout).getStatus()).as("déjà annulée").isEqualTo(409);
        assertThat(version(id, dans2Mois, 360_000, "Nouvelle valeur après annulation")).isEqualTo(201);

        // audit : rémunération masquée
        List<EntreeAudit> audit = mongoTemplate.find(new Query(Criteria.where("objetType").is("GRILLE_SALARIALE")
                .and("objetId").is(id)), EntreeAudit.class);
        assertThat(audit).extracting(EntreeAudit::getAction).extracting(Enum::name)
                .contains("CREATION", "PARAMETRE", "ANNULATION");
        assertThat(audit.toString()).doesNotContain("350000").doesNotContain("360000");
    }

    @Test
    void version_en_vigueur_non_annulable_et_mois_verrouille() throws Exception {
        String id = grilleEnBase(PREFIXE + "V1");
        assertThat(annuler(id, 1, "Annulation d'une version atteinte", tout).getStatus()).isEqualTo(409);

        mongoTemplate.insert(BulletinPaie.builder().matricule(PREFIXE + "B1").statut(StatutBulletin.VALIDE)
                .periode(PeriodePaie.builder().mois(courant.getMonthValue()).annee(courant.getYear()).build()).build());
        assertThat(version(id, courant.atDay(1), 280_000, "Hausse du mois verrouillé")).as("bulletin validé ce mois")
                .isEqualTo(422);
        assertThat(version(id, courant.plusMonths(1).atDay(1), 280_000, "Hausse du mois suivant")).isEqualTo(201);
    }

    @Test
    void put_sans_remuneration_et_sous_verrou_optimiste() throws Exception {
        String id = grilleEnBase(PREFIXE + "P1");
        JsonNode g = json(mockMvc.perform(avec(get(URL + "/{id}", id), tout)).andReturn().getResponse());
        long version = g.get("version").asLong();

        Map<String, Object> salaire = new HashMap<>(Map.of("libelle", "Nouveau libellé", "salaireBase", 999_000));
        assertThat(envoyer(put(URL + "/{id}", id), tout, salaire).getStatus()).as("salaire par le PUT").isEqualTo(400);
        assertThat(envoyer(put(URL + "/{id}", id), tout, Map.of("libelle", "x", "version", version + 5)).getStatus())
                .as("version périmée").isEqualTo(409);
        MockHttpServletResponse ok = envoyer(put(URL + "/{id}", id), tout,
                Map.of("libelle", "Nouveau libellé", "salaireBase", 250_000, "version", version));
        assertThat(ok.getStatus()).as(corps(ok)).isEqualTo(200);
        assertThat(json(ok).get("libelle").asText()).isEqualTo("Nouveau libellé");
    }

    @Test
    void niveaux_des_routes_et_champ_sensible() throws Exception {
        String id = grilleEnBase(PREFIXE + "N1");
        String saisieSansSalaires = jetonCompte("saisie.grille-it@cleanic.sn",
                Map.of("rh.grilleSalariale", NiveauDroit.SAISIE), Set.of());
        String validation = jetonCompte("valid.grille-it@cleanic.sn",
                Map.of("rh.grilleSalariale", NiveauDroit.VALIDATION), EnumSet.of(DroitSensible.SALAIRES));
        LocalDate mois = courant.plusMonths(3).atDay(1);

        MockHttpServletResponse sansDroit = envoyer(post(URL + "/{id}/versions", id), saisieSansSalaires,
                Map.of("dateEffet", mois.toString(), "salaireBase", 1, "motif", "Hausse sans le droit"));
        assertThat(sansDroit.getStatus()).isEqualTo(403);
        assertThat(corps(sansDroit)).contains("CHAMP_SENSIBLE");
        assertThat(version(id, mois, 300_000, "Hausse programmée")).isEqualTo(201);
        assertThat(annuler(id, 2, "Annulation sans le niveau", saisieSansSalaires).getStatus()).isEqualTo(403);
        assertThat(envoyer(post(URL + "/{id}/desactiver", id), validation, Map.of("motif", "Grille abandonnée")).getStatus())
                .as("désactivation en TOUT").isEqualTo(403);
        assertThat(mockMvc.perform(avec(delete(URL + "/{id}", id), tout)).andReturn().getResponse().getStatus())
                .as("plus de suppression").isEqualTo(405);
        assertThat(mockMvc.perform(post(URL + "/{id}/reactiver", id)).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void desactivation_refusee_si_utilisee_puis_reactivation() throws Exception {
        String id = grilleEnBase(PREFIXE + "D1");
        Map<String, Object> motif = Map.of("motif", "Grille remplacée par une autre");
        String employe = mongoTemplate.insert(DossierEmploye.builder().matricule(PREFIXE + "E1").nom("Ba").prenom("Ali")
                .statut(StatutDossierEmploye.ACTIF).categorieCode(PREFIXE + "D1").build()).getId();
        MockHttpServletResponse utilisee = envoyer(post(URL + "/{id}/desactiver", id), tout, motif);
        assertThat(utilisee.getStatus()).isEqualTo(409);
        assertThat(corps(utilisee)).contains("GRILLE_UTILISEE");

        mongoTemplate.remove(new Query(Criteria.where("id").is(employe)), DossierEmploye.class);
        mongoTemplate.insert(BulletinPaie.builder().matricule(PREFIXE + "B2").categorieCode(PREFIXE + "D1")
                .statut(StatutBulletin.BROUILLON).periode(PeriodePaie.builder().mois(1).annee(2026).build()).build());
        assertThat(envoyer(post(URL + "/{id}/desactiver", id), tout, motif).getStatus()).as("bulletin en brouillon")
                .isEqualTo(409);
        mongoTemplate.remove(new Query(Criteria.where("matricule").is(PREFIXE + "B2")), BulletinPaie.class);

        assertThat(envoyer(post(URL + "/{id}/desactiver", id), tout, Map.of("motif", "court")).getStatus()).isEqualTo(400);
        MockHttpServletResponse ok = envoyer(post(URL + "/{id}/desactiver", id), tout, motif);
        assertThat(ok.getStatus()).isEqualTo(200);
        assertThat(json(ok).get("actif").asBoolean()).isFalse();
        assertThat(json(ok).get("motifDesactivation").asText()).isEqualTo("Grille remplacée par une autre");
        assertThat(version(id, courant.plusMonths(2).atDay(1), 1, "Version sur une grille désactivée")).isEqualTo(400);

        MockHttpServletResponse reactivee = mockMvc.perform(avec(post(URL + "/{id}/reactiver", id), tout)).andReturn().getResponse();
        assertThat(json(reactivee).get("actif").asBoolean()).isTrue();
    }

    @Test
    void recherche_cote_serveur() throws Exception {
        grilleEnBase(PREFIXE + "R1", "Agent de propreté");
        grilleEnBase(PREFIXE + "R2", "Chef d'équipe");
        JsonNode l = json(mockMvc.perform(avec(get(URL).param("q", "propret"), tout)).andReturn().getResponse());
        assertThat(l.findValuesAsText("code")).containsExactly(PREFIXE + "R1");
        JsonNode parCode = json(mockMvc.perform(avec(get(URL).param("q", PREFIXE + "R"), tout)).andReturn().getResponse());
        assertThat(parCode.findValuesAsText("code")).containsExactly(PREFIXE + "R1", PREFIXE + "R2");
        JsonNode special = json(mockMvc.perform(avec(get(URL).param("q", "d'équipe ("), tout)).andReturn().getResponse());
        assertThat(special).as("caractères spéciaux sans erreur").isEmpty();
    }

    // ------------------------------------------------------------------ outils

    private String grilleEnBase(String code) {
        return grilleEnBase(code, "Grille " + code);
    }

    private String grilleEnBase(String code, String libelle) {
        return mongoTemplate.insert(CategorieProfessionnelle.builder().code(code).libelle(libelle).actif(true)
                .versions(new ArrayList<>(List.of(VersionGrille.builder().numero(1).dateEffet(LocalDate.of(2000, 1, 1))
                        .salaireBase(250_000L).origine("MIGRATION").motif("Jeu d'essai").build())))
                .build()).getId();
    }

    private int version(String id, LocalDate dateEffet, long salaire, String motif) throws Exception {
        return envoyer(post(URL + "/{id}/versions", id), tout,
                Map.of("dateEffet", dateEffet.toString(), "salaireBase", salaire, "motif", motif)).getStatus();
    }

    private MockHttpServletResponse annuler(String id, int numero, String motif, String jeton) throws Exception {
        return envoyer(post(URL + "/{id}/versions/{n}/annuler", id, numero), jeton, Map.of("motif", motif));
    }

    private MockHttpServletResponse envoyer(MockHttpServletRequestBuilder req, String jeton, Map<String, ?> corps)
            throws Exception {
        return mockMvc.perform(avec(req.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(corps)), jeton)).andReturn().getResponse();
    }

    private JsonNode json(MockHttpServletResponse r) throws Exception {
        return objectMapper.readTree(corps(r));
    }

    private static String corps(MockHttpServletResponse r) throws Exception {
        return r.getContentAsString(StandardCharsets.UTF_8);
    }
}
