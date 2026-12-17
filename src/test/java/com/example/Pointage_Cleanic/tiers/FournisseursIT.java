package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.parametres.ElementListe;
import com.example.Pointage_Cleanic.migrations.EcrivainParametresMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Référentiel fournisseur (lot 1 / 1f, B2), sécurité active : fiches tenues par les Finances
 * ({@code finances.fournisseurs}), lues par le Stock, la Chimie et le Terrain sur
 * {@code /api/referentiels/fournisseurs} ; condition de paiement prise dans la liste
 * {@code entreprise.conditionsPaiement} ; désactivation refusée pour un fournisseur principal d'un
 * article actif ou d'un bon d'entrée en cours (409 {@code TIERS_UTILISE}).
 */
class FournisseursIT extends SecuriteITBase {

    private static final String PREFIXE = "Fournisseurs IT ";
    private static final String LISTE = "entreprise.conditionsPaiement";

    private String finances;
    private String responsable;

    @BeforeEach
    void preparer() {
        nettoyer();
        finances = jetonCompte("compta.frs-it@cleanic.sn", Map.of("finances.fournisseurs", NiveauDroit.SAISIE), Set.of());
        responsable = jetonCompte("resp.frs-it@cleanic.sn", Map.of("finances.fournisseurs", NiveauDroit.TOUT), Set.of());
        mongoTemplate.insert(ElementListe.builder().liste(LISTE).code("FRSIT_30J").libelle("30 jours fin de mois")
                .ordre(10).actif(true).dateDebut(EcrivainParametresMigration.DEBUT_HISTORIQUE)
                .creePar("test").creeLe(LocalDateTime.now()).build());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("raisonSociale").regex("^" + PREFIXE)), Fournisseur.class);
        mongoTemplate.remove(new Query(Criteria.where("code").is("FRSIT_30J")), ElementListe.class);
        mongoTemplate.getCollection("articles").deleteMany(new Document("code", "FRSIT-ART"));
        mongoTemplate.getCollection("stockv2_bons_entree").deleteMany(new Document("reference", "FRSIT-BE"));
    }

    private MvcResult appel(MockHttpServletRequestBuilder req, String jeton, Object corps) throws Exception {
        if (corps != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(corps));
        }
        return mockMvc.perform(avec(req, jeton)).andReturn();
    }

    private JsonNode json(MvcResult r) throws Exception {
        return objectMapper.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode creer(Map<String, Object> corps) throws Exception {
        MvcResult r = appel(post("/api/finances/fournisseurs"), finances, corps);
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(201);
        return json(r);
    }

    @Test
    void creation_code_condition_de_paiement_et_doublons() throws Exception {
        JsonNode f = creer(Map.of("raisonSociale", PREFIXE + "Senchim", "ninea", "004 567 890", "conditionPaiement", "FRSIT_30J"));
        assertThat(f.get("code").asText()).matches("FRS-\\d{4,}");
        assertThat(f.get("conditionPaiementLibelle").asText()).isEqualTo("30 jours fin de mois");

        MvcResult condition = appel(post("/api/finances/fournisseurs"), finances,
                Map.of("raisonSociale", PREFIXE + "Autre", "conditionPaiement", "INCONNUE"));
        assertThat(condition.getResponse().getStatus()).isEqualTo(400);
        MvcResult doublon = appel(post("/api/finances/fournisseurs"), finances, Map.of("raisonSociale", PREFIXE + "SENCHIM"));
        assertThat(doublon.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(doublon).get("error").asText()).isEqualTo("DOUBLON");
        assertThat(json(appel(get("/api/finances/fournisseurs").param("q", "004567890"), finances, null))
                .get("totalElements").asLong()).as("recherche par NINEA normalisé").isEqualTo(1);
    }

    @Test
    void condition_de_paiement_facultative_liste_vide_comprise() throws Exception {
        mongoTemplate.remove(new Query(Criteria.where("liste").is(LISTE)), ElementListe.class);
        assertThat(mongoTemplate.count(new Query(Criteria.where("liste").is(LISTE)), ElementListe.class))
                .as("liste des conditions vide, comme au départ").isZero();

        JsonNode f = creer(Map.of("raisonSociale", PREFIXE + "Sans condition"));
        assertThat(f.get("conditionPaiement").isNull()).isTrue();
        MvcResult vide = appel(post("/api/finances/fournisseurs"), finances,
                Map.of("raisonSociale", PREFIXE + "Condition vide", "conditionPaiement", " "));
        assertThat(vide.getResponse().getStatus()).as("valeur vide = pas de condition").isEqualTo(201);

        MvcResult modif = appel(put("/api/finances/fournisseurs/{id}", f.get("id").asText()), finances,
                Map.of("raisonSociale", PREFIXE + "Sans condition", "ville", "Thiès"));
        assertThat(modif.getResponse().getStatus()).as(modif.getResponse().getContentAsString()).isEqualTo(200);
        assertThat(json(modif).get("conditionPaiement").isNull()).isTrue();
        assertThat(json(modif).get("ville").asText()).isEqualTo("Thiès");
    }

    @Test
    void desactivation_refusee_si_fournisseur_principal_ou_bon_en_cours() throws Exception {
        String id = creer(Map.of("raisonSociale", PREFIXE + "Bolloré")).get("id").asText();
        ObjectId article = new ObjectId();
        mongoTemplate.getCollection("articles").insertOne(new Document("_id", article).append("code", "FRSIT-ART")
                .append("libelle", "Article").append("actif", true).append("fournisseurPrincipalId", id));
        mongoTemplate.getCollection("stockv2_bons_entree").insertOne(new Document("reference", "FRSIT-BE")
                .append("statut", "SOUMIS").append("fournisseurId", id));

        assertThat(appel(post("/api/finances/fournisseurs/{id}/desactiver", id), finances, Map.of("motif", "Fournisseur liquidé"))
                .getResponse().getStatus()).as("SAISIE ne suffit pas").isEqualTo(403);
        MvcResult utilise = appel(post("/api/finances/fournisseurs/{id}/desactiver", id), responsable,
                Map.of("motif", "Fournisseur liquidé"));
        assertThat(utilise.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(utilise).get("error").asText()).isEqualTo("TIERS_UTILISE");
        assertThat(json(utilise).get("message").asText()).contains("1 article(s)").contains("1 bon(s) d'entrée");

        mongoTemplate.getCollection("articles").updateOne(new Document("_id", article),
                new Document("$set", new Document("actif", false)));
        mongoTemplate.getCollection("stockv2_bons_entree").updateOne(new Document("reference", "FRSIT-BE"),
                new Document("$set", new Document("statut", "EFFECTIF")));
        MvcResult ok = appel(post("/api/finances/fournisseurs/{id}/desactiver", id), responsable,
                Map.of("motif", "Fournisseur liquidé"));
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(ok).get("actif").asBoolean()).isFalse();
    }

    @Test
    void referentiel_lu_par_stock_chimie_terrain_et_profils_de_depart() throws Exception {
        String id = creer(Map.of("raisonSociale", PREFIXE + "Sotiba")).get("id").asText();
        Map<String, String> lecteurs = Map.of(
                "Stock", jetonCompte("stock.frs-it@cleanic.sn", Map.of("stock.bonsEntree", NiveauDroit.SAISIE), Set.of()),
                "Chimie", jetonCompte("chimie.frs-it@cleanic.sn", Map.of("productionChimie.matieresPremieres", NiveauDroit.LECTURE), Set.of()),
                "Terrain", jetonCompte("terrain.frs-it@cleanic.sn", Map.of("terrain.phytosanitaire", NiveauDroit.LECTURE), Set.of()));
        for (Map.Entry<String, String> l : lecteurs.entrySet()) {
            MvcResult r = appel(get("/api/referentiels/fournisseurs").param("q", "sotiba"), l.getValue(), null);
            assertThat(r.getResponse().getStatus()).as(l.getKey()).isEqualTo(200);
            assertThat(json(r).get("content").findValuesAsText("id")).containsExactly(id);
            assertThat(appel(get("/api/finances/fournisseurs/{id}", id), l.getValue(), null).getResponse().getStatus())
                    .as(l.getKey() + " : la fiche reste aux Finances").isEqualTo(403);
        }
        String rh = jetonCompte("rh.frs-it@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of());
        assertThat(appel(get("/api/referentiels/fournisseurs"), rh, null).getResponse().getStatus()).isEqualTo(403);
        assertThat(mockMvc.perform(get("/api/referentiels/fournisseurs")).andReturn().getResponse().getStatus()).isEqualTo(401);

        assertThat(appel(get("/api/finances/fournisseurs/{id}", id), jetonDirectrice(), null).getResponse().getStatus())
                .isEqualTo(200);
        String rf = jeton(compte("rf.frs-it@cleanic.sn", profil("RESPONSABLE_FINANCES")));
        assertThat(appel(post("/api/finances/fournisseurs/{id}/desactiver", id), rf, Map.of("motif", "Doublon de saisie relevé"))
                .getResponse().getStatus()).isEqualTo(200);
        String comptable = jeton(compte("cpt.frs-it@cleanic.sn", profil("COMPTABLE")));
        assertThat(appel(post("/api/finances/fournisseurs"), comptable, Map.of("raisonSociale", PREFIXE + "Par comptable"))
                .getResponse().getStatus()).isEqualTo(201);
    }
}
