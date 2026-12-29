package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Numéro du second facteur (lot 1 / 1k, B5, décision du 28/12) : propre au compte ; le titulaire le
 * change avec son mot de passe et un code reçu au nouveau numéro ; pour un autre compte, seul un
 * compte DIRECTION le change, jamais pour lui-même ; tout changement est journalisé, numéros masqués.
 * Recalcul du drapeau {@code doubleAuthentification} des comptes quand un profil change.
 */
class TelephoneSecuriteIT extends DoubleAuthentificationITBase {

    private static final String ANCIEN = "+221770000301";
    private static final String NOUVEAU = "+221770000302";

    // ─── Titulaire ──────────────────────────────────────────────────────────────────────────

    @Test
    void le_titulaire_change_son_numero_avec_son_mot_de_passe_et_un_code() throws Exception {
        Compte c = compteAvec("titulaire.tel@cleanic.sn", ANCIEN, profil("RESPONSABLE_FINANCES"));
        String jeton = jeton(c);
        liberer(NOUVEAU);

        JsonNode etat = json(appel(get("/api/moi/telephone-securite"), jeton, null));
        assertThat(etat.get("telephoneMasque").asText()).isEqualTo("+221 •• ••• •• 01");
        assertThat(etat.get("doubleAuthentificationExigee").asBoolean()).isTrue();
        assertThat(etat.get("verificationParSms").asBoolean()).isTrue();

        MockHttpServletResponse r = appel(post("/api/moi/telephone-securite"), jeton,
                Map.of("motDePasse", MDP, "telephone", "77 000 03 02"));
        assertThat(r.getStatus()).isEqualTo(202);
        JsonNode etape = json(r);
        assertThat(etape.get("telephoneMasque").asText()).isEqualTo("+221 •• ••• •• 02");
        assertThat(etape.toString()).doesNotContain("770000302");
        // Rien n'a changé avant le code.
        assertThat(numero(c)).isEqualTo(ANCIEN);

        String code = dernierCode(NOUVEAU);
        MockHttpServletResponse v = appel(post("/api/moi/telephone-securite/verifier"), jeton,
                Map.of("defi", etape.get("defi").asText(), "code", code));
        assertThat(v.getStatus()).isEqualTo(200);
        assertThat(json(v).get("telephoneMasque").asText()).isEqualTo("+221 •• ••• •• 02");
        assertThat(numero(c)).isEqualTo(NOUVEAU);

        EntreeAcces e = derniere(TypeEvenementAcces.MODIFICATION_TELEPHONE_SECURITE);
        assertThat(e.getCompteId()).isEqualTo(c.getId());
        assertThat(e.getDetails()).containsEntry("ancien", "+221 •• ••• •• 01").containsEntry("nouveau", "+221 •• ••• •• 02");
        aucunNumeroEnClairDansLesJournaux();

        // Le défi ne sert qu'une fois.
        assertThat(appel(post("/api/moi/telephone-securite/verifier"), jeton,
                Map.of("defi", etape.get("defi").asText(), "code", code)).getStatus()).isEqualTo(401);
    }

    @Test
    void mot_de_passe_faux_code_faux_numero_invalide_ou_pris_sont_refuses() throws Exception {
        Compte c = compteAvec("titulaire.refus@cleanic.sn", ANCIEN, profil("RESPONSABLE_FINANCES"));
        compteAvec("autre.tel@cleanic.sn", NOUVEAU, profil("COMPTABLE"));
        String jeton = jeton(c);

        MockHttpServletResponse faux = appel(post("/api/moi/telephone-securite"), jeton,
                Map.of("motDePasse", "mauvais", "telephone", "770000399"));
        assertThat(faux.getStatus()).isEqualTo(400);
        assertThat(json(faux).get("error").asText()).isEqualTo("MOT_DE_PASSE_INCORRECT");

        MockHttpServletResponse invalide = appel(post("/api/moi/telephone-securite"), jeton,
                Map.of("motDePasse", MDP, "telephone", "12345"));
        assertThat(invalide.getStatus()).isEqualTo(400);

        MockHttpServletResponse pris = appel(post("/api/moi/telephone-securite"), jeton,
                Map.of("motDePasse", MDP, "telephone", NOUVEAU));
        assertThat(pris.getStatus()).isEqualTo(409);
        assertThat(json(pris).get("error").asText()).isEqualTo("TELEPHONE_DEJA_UTILISE");

        liberer("+221770000399");
        JsonNode etape = json(appel(post("/api/moi/telephone-securite"), jeton,
                Map.of("motDePasse", MDP, "telephone", "770000399")));
        String code = dernierCode("+221770000399");
        MockHttpServletResponse mauvais = appel(post("/api/moi/telephone-securite/verifier"), jeton,
                Map.of("defi", etape.get("defi").asText(), "code", autreCode(code)));
        assertThat(mauvais.getStatus()).isEqualTo(401);
        assertThat(json(mauvais).get("error").asText()).isEqualTo("CODE_INVALIDE");
        assertThat(numero(c)).isEqualTo(ANCIEN);
        assertThat(types()).doesNotContain(TypeEvenementAcces.MODIFICATION_TELEPHONE_SECURITE);
    }

    @Test
    void trois_mots_de_passe_faux_verrouillent_l_identifiant() throws Exception {
        Compte c = compteAvec("titulaire.verrou@cleanic.sn", ANCIEN, profil("RESPONSABLE_FINANCES"));
        String jeton = jeton(c);
        Map<String, Object> corps = Map.of("motDePasse", "mauvais", "telephone", "770000398");
        assertThat(appel(post("/api/moi/telephone-securite"), jeton, corps).getStatus()).isEqualTo(400);
        assertThat(appel(post("/api/moi/telephone-securite"), jeton, corps).getStatus()).isEqualTo(400);
        assertThat(appel(post("/api/moi/telephone-securite"), jeton, corps).getStatus()).isEqualTo(423);
        // Verrouillé : même le bon mot de passe est refusé, et la connexion aussi.
        assertThat(appel(post("/api/moi/telephone-securite"), jeton,
                Map.of("motDePasse", MDP, "telephone", "770000398")).getStatus()).isEqualTo(423);
        assertThat(connexion("titulaire.verrou@cleanic.sn").getStatus()).isEqualTo(423);
    }

    // ─── Direction ──────────────────────────────────────────────────────────────────────────

    @Test
    void la_direction_change_le_numero_d_un_autre_compte_avec_un_motif() throws Exception {
        Compte cible = compteAvec("cible.tel@cleanic.sn", ANCIEN, profil("COMPTABLE"));
        Compte directrice = compte("directrice.tel@cleanic.sn", profil(Profil.DIRECTION), profil(Profil.ADMIN));
        liberer(NOUVEAU);

        // Étape en cours de la cible : invalidée par le changement (le code est parti à l'ancien numéro).
        String defi = json(connexion("cible.tel@cleanic.sn")).get("defi").asText();

        MockHttpServletResponse court = appel(post("/api/parametres/comptes/" + cible.getId() + "/telephone-securite"),
                jeton(directrice), Map.of("telephone", NOUVEAU, "motif", "court"));
        assertThat(court.getStatus()).isEqualTo(400);

        MockHttpServletResponse r = appel(post("/api/parametres/comptes/" + cible.getId() + "/telephone-securite"),
                jeton(directrice), Map.of("telephone", "+221 77 000 03 02", "motif", "téléphone perdu, nouveau numéro"));
        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode dto = json(r);
        assertThat(dto.get("telephoneSecurite").asText()).isEqualTo(NOUVEAU);
        assertThat(dto.get("telephoneSecuriteRenseigne").asBoolean()).isTrue();
        assertThat(dto.get("doubleAuthentification").asBoolean()).isTrue();
        assertThat(numero(cible)).isEqualTo(NOUVEAU);
        assertThat(code(defi, dernierCode(ANCIEN)).getStatus()).isEqualTo(401);

        EntreeAcces e = derniere(TypeEvenementAcces.MODIFICATION_TELEPHONE_SECURITE);
        assertThat(e.getCompteId()).isEqualTo(cible.getId());
        assertThat(e.getAuteurId()).isEqualTo(directrice.getId());
        assertThat(e.getMotif()).isEqualTo("téléphone perdu, nouveau numéro");
        aucunNumeroEnClairDansLesJournaux();

        // Retrait (numéro vide).
        Map<String, Object> retrait = new HashMap<>();
        retrait.put("telephone", null);
        retrait.put("motif", "compte sans téléphone professionnel");
        MockHttpServletResponse sans = appel(post("/api/parametres/comptes/" + cible.getId() + "/telephone-securite"),
                jeton(directrice), retrait);
        assertThat(sans.getStatus()).isEqualTo(200);
        assertThat(json(sans).get("telephoneSecuriteRenseigne").asBoolean()).isFalse();
        assertThat(numero(cible)).isNull();
    }

    @Test
    void reserve_a_la_direction_jamais_pour_soi_et_jamais_sans_jeton() throws Exception {
        Compte cible = compteAvec("cible.garde@cleanic.sn", ANCIEN, profil("COMPTABLE"));
        Compte admin = compte("admin.tel@cleanic.sn", profil(Profil.ADMIN));
        Compte directrice = compte("directrice.garde@cleanic.sn", profil(Profil.DIRECTION));
        Map<String, Object> corps = Map.of("telephone", "770000397", "motif", "changement demandé par écrit");

        MockHttpServletResponse adminSeul = appel(post("/api/parametres/comptes/" + cible.getId() + "/telephone-securite"),
                jeton(admin), corps);
        assertThat(adminSeul.getStatus()).isEqualTo(403);
        assertThat(json(adminSeul).get("error").asText()).isEqualTo("RESERVE_DIRECTION");

        MockHttpServletResponse soi = appel(post("/api/parametres/comptes/" + directrice.getId() + "/telephone-securite"),
                jeton(directrice), corps);
        assertThat(soi.getStatus()).isEqualTo(403);
        assertThat(json(soi).get("error").asText()).isEqualTo("AUTO_MODIFICATION");

        assertThat(mockMvc.perform(post("/api/parametres/comptes/" + cible.getId() + "/telephone-securite")
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(corps)))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(appel(post("/api/parametres/comptes/" + cible.getId() + "/telephone-securite"),
                jetonSansDroit(), corps).getStatus()).isEqualTo(403);
        assertThat(numero(cible)).isEqualTo(ANCIEN);
    }

    @Test
    void le_numero_est_masque_pour_un_admin_seul_et_visible_pour_la_direction() throws Exception {
        Compte cible = compteAvec("cible.masque@cleanic.sn", ANCIEN, profil("COMPTABLE"));
        JsonNode vuAdmin = json(appel(get("/api/parametres/comptes/" + cible.getId()),
                jeton(compte("admin.masque@cleanic.sn", profil(Profil.ADMIN))), null));
        assertThat(vuAdmin.get("telephoneSecurite").isNull()).isTrue();
        assertThat(vuAdmin.get("_masques").toString()).contains("telephoneSecurite");
        assertThat(vuAdmin.get("telephoneSecuriteRenseigne").asBoolean()).isTrue();

        JsonNode vuDirection = json(appel(get("/api/parametres/comptes/" + cible.getId()),
                jeton(compte("directrice.masque@cleanic.sn", profil(Profil.DIRECTION))), null));
        assertThat(vuDirection.get("telephoneSecurite").asText()).isEqualTo(ANCIEN);
    }

    // ─── Profils ────────────────────────────────────────────────────────────────────────────

    @Test
    void la_case_double_authentification_d_un_profil_recalcule_ses_comptes() throws Exception {
        Profil p = profilDeTest(Map.of("stock.catalogue", com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.LECTURE),
                java.util.Set.of());
        Compte porteur = compte("porteur.profil@cleanic.sn", p);
        Compte directrice = compte("directrice.profil@cleanic.sn", profil(Profil.DIRECTION), profil(Profil.ADMIN));
        assertThat(mongoTemplate.findById(porteur.getId(), Compte.class).isDoubleAuthentification()).isFalse();

        Profil actuel = profilRepository.findById(p.getId()).orElseThrow();
        Map<String, Object> corps = new HashMap<>();
        corps.put("libelle", actuel.getLibelle());
        corps.put("droits", Map.of("stock.catalogue", "LECTURE"));
        corps.put("droitsSensibles", List.of());
        corps.put("doubleAuthentification", true);
        corps.put("version", actuel.getVersion());
        MockHttpServletResponse r = appel(put("/api/parametres/profils/" + p.getId()), jeton(directrice), corps);
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(mongoTemplate.findById(porteur.getId(), Compte.class).isDoubleAuthentification()).isTrue();

        // Remise en l'état pour les autres tests (profil partagé par son code).
        corps.put("doubleAuthentification", false);
        corps.put("version", profilRepository.findById(p.getId()).orElseThrow().getVersion());
        assertThat(appel(put("/api/parametres/profils/" + p.getId()), jeton(directrice), corps).getStatus()).isEqualTo(200);
        assertThat(mongoTemplate.findById(porteur.getId(), Compte.class).isDoubleAuthentification()).isFalse();
    }

    // ─── Outils ─────────────────────────────────────────────────────────────────────────────

    private MockHttpServletResponse appel(MockHttpServletRequestBuilder req, String jeton, Object corps) throws Exception {
        if (corps != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(corps));
        }
        return mockMvc.perform(avec(req, jeton)).andReturn().getResponse();
    }

    private String numero(Compte c) {
        Compte relu = mongoTemplate.findById(c.getId(), Compte.class);
        return relu.getIdentifiants() == null ? null : relu.getIdentifiants().getTelephone();
    }

    private void liberer(String numero) {
        mongoTemplate.updateMulti(new org.springframework.data.mongodb.core.query.Query(
                        org.springframework.data.mongodb.core.query.Criteria.where("identifiants.telephone").is(numero)),
                new org.springframework.data.mongodb.core.query.Update().unset("identifiants.telephone"), Compte.class);
    }

    private EntreeAcces derniere(TypeEvenementAcces type) {
        return mongoTemplate.findAll(EntreeAcces.class).stream().filter(e -> e.getType() == type)
                .reduce((a, b) -> b).orElseThrow();
    }

    /** Journal des accès et journal d'audit : jamais un numéro en clair. */
    private void aucunNumeroEnClairDansLesJournaux() {
        for (String collection : List.of("journal_acces", JournalAudit.COLLECTION)) {
            for (Document d : mongoTemplate.getCollection(collection).find()) {
                assertThat(d.toJson()).as(collection).doesNotContain("770000301").doesNotContain("770000302");
            }
        }
    }
}
