package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Référentiel client (lot 1 / 1f, B1), sécurité active : fiches tenues par le Commercial
 * ({@code commercial.clients}), lues par les autres modules sur {@code /api/referentiels/clients} ;
 * code attribué par le serveur, NINEA et raison sociale uniques (409 {@code DOUBLON}), désactivation
 * motivée en TOUT, refusée pour un client qui a un site actif (409 {@code TIERS_UTILISE}).
 */
class ClientsIT extends SecuriteITBase {

    private static final String PREFIXE = "Clients IT ";

    private String commercial;
    private String responsable;

    @BeforeEach
    void preparer() {
        nettoyer();
        commercial = jetonCompte("commercial.clients-it@cleanic.sn",
                Map.of("commercial.clients", NiveauDroit.SAISIE), Set.of());
        responsable = jetonCompte("resp.clients-it@cleanic.sn",
                Map.of("commercial.clients", NiveauDroit.TOUT), Set.of());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("raisonSociale").regex("^" + PREFIXE)), Client.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^CLIIT-")), SiteClient.class);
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

    private JsonNode creer(String raison, String ninea) throws Exception {
        MvcResult r = appel(post("/api/commercial/clients"), commercial,
                Map.of("raisonSociale", raison, "ninea", ninea == null ? "" : ninea, "statut", "CLIENT",
                        "contacts", java.util.List.of(Map.of("nom", "Awa Diop", "fonction", "Achats"),
                                Map.of("nom", "", "telephone", ""))));
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(201);
        return json(r);
    }

    @Test
    void creation_code_attribue_doublons_refuses_et_audit() throws Exception {
        JsonNode a = creer(PREFIXE + "Banque Atlantique", "0012 345 6G2");
        JsonNode b = creer(PREFIXE + "Sonatel", null);

        assertThat(a.get("code").asText()).matches("CLI-\\d{4,}");
        assertThat(b.get("code").asText()).isNotEqualTo(a.get("code").asText());
        assertThat(a.get("ninea").asText()).as("NINEA normalisé").isEqualTo("00123456G2");
        assertThat(a.get("contacts")).as("ligne de contact vide retirée").hasSize(1);
        assertThat(a.get("actif").asBoolean()).isTrue();
        Client enBase = mongoTemplate.findById(a.get("id").asText(), Client.class);
        assertThat(enBase.getRaisonSocialeNormalisee()).isEqualTo("clients it banque atlantique");
        assertThat(enBase.getCreePar()).isNotBlank();
        assertThat(mongoTemplate.exists(new Query(Criteria.where("objetType").is("CLIENT")
                .and("objetId").is(a.get("id").asText())), EntreeAudit.class)).isTrue();

        MvcResult memeNom = appel(post("/api/commercial/clients"), commercial,
                Map.of("raisonSociale", PREFIXE + "BANQUE  atlantique."));
        assertThat(memeNom.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(memeNom).get("error").asText()).isEqualTo("DOUBLON");
        MvcResult memeNinea = appel(post("/api/commercial/clients"), commercial,
                Map.of("raisonSociale", PREFIXE + "Autre", "ninea", "00123456g2"));
        assertThat(json(memeNinea).get("error").asText()).isEqualTo("DOUBLON");
        assertThat(appel(post("/api/commercial/clients"), commercial, Map.of("raisonSociale", " "))
                .getResponse().getStatus()).isEqualTo(400);

        MvcResult modif = appel(put("/api/commercial/clients/{id}", b.get("id").asText()), commercial,
                Map.of("raisonSociale", PREFIXE + "Sonatel SA", "ville", "Dakar", "code", "PIRATE"));
        assertThat(modif.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(modif).get("code").asText()).as("code jamais modifié").isEqualTo(b.get("code").asText());
        assertThat(json(modif).get("ville").asText()).isEqualTo("Dakar");
        assertThat(mongoTemplate.getCollection(CodesTiers.COLLECTION).countDocuments(new org.bson.Document("_id", "CLI")))
                .isEqualTo(1);
    }

    @Test
    void desactivation_motivee_en_tout_refusee_si_un_site_actif() throws Exception {
        String id = creer(PREFIXE + "Hôpital Principal", null).get("id").asText();
        String siteId = mongoTemplate.insert(SiteClient.builder().code("CLIIT-1").nom("Site IT").clientId(id)
                .actif(true).build()).getId();

        assertThat(appel(post("/api/commercial/clients/{id}/desactiver", id), commercial,
                Map.of("motif", "Contrat terminé en décembre")).getResponse().getStatus())
                .as("SAISIE ne suffit pas").isEqualTo(403);
        assertThat(appel(post("/api/commercial/clients/{id}/desactiver", id), responsable, Map.of("motif", "court"))
                .getResponse().getStatus()).isEqualTo(400);
        MvcResult utilise = appel(post("/api/commercial/clients/{id}/desactiver", id), responsable,
                Map.of("motif", "Contrat terminé en décembre"));
        assertThat(utilise.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(utilise).get("error").asText()).isEqualTo("TIERS_UTILISE");
        assertThat(json(utilise).get("message").asText()).contains("1 site(s) actif(s)");

        SiteClient site = mongoTemplate.findById(siteId, SiteClient.class);
        site.setActif(false);
        mongoTemplate.save(site);
        MvcResult ok = appel(post("/api/commercial/clients/{id}/desactiver", id), responsable,
                Map.of("motif", "Contrat terminé en décembre"));
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(ok).get("actif").asBoolean()).isFalse();
        assertThat(json(ok).get("motifDesactivation").asText()).isEqualTo("Contrat terminé en décembre");

        assertThat(json(appel(get("/api/commercial/clients").param("q", PREFIXE + "Hôpital").param("actif", "true"),
                commercial, null)).get("totalElements").asLong()).as("client désactivé hors des actifs").isZero();
        assertThat(json(appel(post("/api/commercial/clients/{id}/reactiver", id), responsable, null))
                .get("actif").asBoolean()).isTrue();
    }

    @Test
    void referentiel_lu_par_terrain_et_stock_refuse_a_la_rh_et_a_l_admin() throws Exception {
        String id = creer(PREFIXE + "Ecobank", null).get("id").asText();
        creer(PREFIXE + "Ancien client", null);

        Map<String, String> lecteurs = Map.of(
                "Terrain", jetonCompte("terrain.clients-it@cleanic.sn", Map.of("terrain.sitesClients", NiveauDroit.LECTURE), Set.of()),
                "Stock", jetonCompte("stock.clients-it@cleanic.sn", Map.of("stock.bonsSortie", NiveauDroit.SAISIE), Set.of()),
                "Référentiel seul", jetonCompte("ref.clients-it@cleanic.sn", Map.of("referentiels.clients", NiveauDroit.LECTURE), Set.of()));
        for (Map.Entry<String, String> l : lecteurs.entrySet()) {
            MvcResult r = appel(get("/api/referentiels/clients").param("q", "ecobank"), l.getValue(), null);
            assertThat(r.getResponse().getStatus()).as(l.getKey()).isEqualTo(200);
            assertThat(json(r).get("content").findValuesAsText("id")).as(l.getKey()).containsExactly(id);
            assertThat(appel(get("/api/referentiels/clients/{id}", id), l.getValue(), null).getResponse().getStatus())
                    .isEqualTo(200);
            assertThat(appel(get("/api/commercial/clients"), l.getValue(), null).getResponse().getStatus())
                    .as(l.getKey() + " : la fiche complète reste au Commercial").isEqualTo(403);
        }
        assertThat(mockMvc.perform(get("/api/referentiels/clients")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(appel(get("/api/referentiels/clients"), jetonAdmin(), null).getResponse().getStatus()).isEqualTo(403);
        String rh = jetonCompte("rh.clients-it@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of());
        assertThat(appel(get("/api/referentiels/clients"), rh, null).getResponse().getStatus()).isEqualTo(403);
        assertThat(appel(get("/api/referentiels/clients/{id}", "inconnu"), commercial, null).getResponse().getStatus())
                .isEqualTo(404);
        assertThat(appel(post("/api/commercial/clients"), jetonCompte("lecture.clients-it@cleanic.sn",
                Map.of("commercial.clients", NiveauDroit.LECTURE), Set.of()), Map.of("raisonSociale", PREFIXE + "X"))
                .getResponse().getStatus()).as("LECTURE ne crée pas").isEqualTo(403);
    }

    @Test
    void profils_de_depart_directrice_lit_responsable_commercial_desactive() throws Exception {
        String id = creer(PREFIXE + "Profils", null).get("id").asText();
        assertThat(appel(get("/api/commercial/clients/{id}", id), jetonDirectrice(), null).getResponse().getStatus())
                .isEqualTo(200);
        assertThat(appel(post("/api/commercial/clients"), jetonDirectrice(), Map.of("raisonSociale", PREFIXE + "D"))
                .getResponse().getStatus()).as("Direction : lecture, pas de saisie courante").isEqualTo(403);
        String rc = jeton(compte("rc.clients-it@cleanic.sn", profil("RESPONSABLE_COMMERCIAL")));
        assertThat(appel(post("/api/commercial/clients/{id}/desactiver", id), rc, Map.of("motif", "Doublon de saisie relevé"))
                .getResponse().getStatus()).isEqualTo(200);
    }
}
