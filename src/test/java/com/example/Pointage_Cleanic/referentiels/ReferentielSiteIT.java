package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Référentiel site (lot 1 / 1d, D8, critère d'acceptation {@code ReferentielSiteIT}), sécurité
 * active :
 * <ul>
 *   <li>un site créé dans Terrain est lisible par RH, Stock, Terrain et Chimie sur
 *       {@code /api/referentiels/sites} ; un compte sans module consommateur (ADMIN seul) est refusé ;</li>
 *   <li>création refusée sans {@code clientId} quand {@code terrain.site.clientObligatoire} est vrai ;</li>
 *   <li>{@code terrain.site.contratObligatoire} respecté pour un site actif (création et réactivation) ;</li>
 *   <li>un site ne se supprime pas : il se désactive avec un motif tracé au journal d'audit.</li>
 * </ul>
 * L'affectation RH par {@code siteId} est vérifiée en B3 (même classe).
 */
class ReferentielSiteIT extends SecuriteITBase {

    private static final String PREFIXE = "REFSITE-";

    @Autowired
    private ParametreService parametres;

    private String terrain;

    @BeforeEach
    void preparer() {
        nettoyer();
        terrain = jetonCompte("terrain.refsite@cleanic.sn", Map.of("terrain.sitesClients", NiveauDroit.SAISIE), Set.of());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + PREFIXE)), SiteClient.class);
        for (String cle : List.of(DefinitionsParametres.Site.CLIENT_OBLIGATOIRE, DefinitionsParametres.Site.CONTRAT_OBLIGATOIRE)) {
            mongoTemplate.remove(new Query(Criteria.where("cle").is(cle)), "parametres");
            parametres.invalider(cle);
        }
    }

    private static String siteJson(String code, String clientId, String contratId, boolean actif) {
        return """
                {"code":"%s","nom":"Site %s","adresse":"Rue 1","ville":"Dakar","frequencePassage":"QUOTIDIEN",
                 "contactPrincipal":{"nom":"Contact"},"actif":%s%s%s}
                """.formatted(code, code, actif,
                clientId == null ? "" : ",\"clientId\":\"" + clientId + "\"",
                contratId == null ? "" : ",\"contratClientId\":\"" + contratId + "\"");
    }

    private MvcResult creer(String json) throws Exception {
        MockMultipartFile part = new MockMultipartFile("site", "site.json", MediaType.APPLICATION_JSON_VALUE, json.getBytes());
        return mockMvc.perform(avec(multipart("/api/terrain/sites-clients").file(part), terrain)).andReturn();
    }

    private void activer(String cle) throws Exception {
        int statut = mockMvc.perform(avec(post("/api/parametres/{cle}/versions", cle), jetonAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"valeur\":true,\"dateEffet\":\"" + parametres.aujourdhui() + "\",\"motif\":\"essai du référentiel site\"}"))
                .andReturn().getResponse().getStatus();
        assertThat(statut).as("programmation de " + cle).isEqualTo(201);
    }

    @Test
    void un_site_cree_dans_terrain_est_lisible_par_rh_stock_terrain_et_chimie() throws Exception {
        MvcResult cree = creer(siteJson(PREFIXE + "A", null, null, true));
        assertThat(cree.getResponse().getStatus()).as(cree.getResponse().getContentAsString()).isEqualTo(201);
        String id = objectMapper.readTree(cree.getResponse().getContentAsString()).get("id").asText();

        Map<String, String> lecteurs = Map.of(
                "RH", jetonCompte("rh.refsite@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of()),
                "Stock", jetonCompte("stock.refsite@cleanic.sn", Map.of("stock.catalogue", NiveauDroit.LECTURE), Set.of()),
                "Terrain", jetonCompte("planning.refsite@cleanic.sn", Map.of("terrain.planning", NiveauDroit.LECTURE), Set.of()),
                "Chimie", jetonCompte("chimie.refsite@cleanic.sn", Map.of("productionChimie.ordresFabrication", NiveauDroit.LECTURE), Set.of()),
                "Référentiel seul", jetonCompte("ref.refsite@cleanic.sn", Map.of("referentiels.sites", NiveauDroit.LECTURE), Set.of()));
        for (Map.Entry<String, String> l : lecteurs.entrySet()) {
            MvcResult r = mockMvc.perform(avec(get("/api/referentiels/sites").param("q", PREFIXE + "A"), l.getValue())).andReturn();
            assertThat(r.getResponse().getStatus()).as(l.getKey()).isEqualTo(200);
            JsonNode contenu = objectMapper.readTree(r.getResponse().getContentAsString()).get("content");
            assertThat(contenu).as(l.getKey()).hasSize(1);
            assertThat(contenu.get(0).get("id").asText()).isEqualTo(id);
            assertThat(contenu.get(0).get("gps").asBoolean()).isFalse();

            assertThat(mockMvc.perform(avec(get("/api/referentiels/sites/{id}", id), l.getValue()))
                    .andReturn().getResponse().getStatus()).as(l.getKey() + " par id").isEqualTo(200);
        }

        assertThat(mockMvc.perform(get("/api/referentiels/sites")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(avec(get("/api/referentiels/sites"), jetonAdmin())).andReturn().getResponse().getStatus())
                .as("ADMIN seul : aucun module consommateur").isEqualTo(403);
    }

    @Test
    void client_obligatoire_quand_le_parametre_est_active() throws Exception {
        assertThat(creer(siteJson(PREFIXE + "B", null, null, true)).getResponse().getStatus())
                .as("paramètre à faux (jusqu'à 1f) : client facultatif").isEqualTo(201);

        activer(DefinitionsParametres.Site.CLIENT_OBLIGATOIRE);
        MvcResult refuse = creer(siteJson(PREFIXE + "C", null, null, true));
        assertThat(refuse.getResponse().getStatus()).isEqualTo(400);
        assertThat(refuse.getResponse().getContentAsString()).contains("Client obligatoire");
        assertThat(creer(siteJson(PREFIXE + "D", "client-1", null, true)).getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    void contrat_obligatoire_pour_un_site_actif_quand_le_parametre_est_active() throws Exception {
        activer(DefinitionsParametres.Site.CONTRAT_OBLIGATOIRE);
        assertThat(creer(siteJson(PREFIXE + "E", null, null, true)).getResponse().getStatus()).isEqualTo(400);
        assertThat(creer(siteJson(PREFIXE + "F", null, "contrat-1", true)).getResponse().getStatus()).isEqualTo(201);

        MvcResult inactif = creer(siteJson(PREFIXE + "G", null, null, false));
        assertThat(inactif.getResponse().getStatus()).as("un site inactif n'exige pas de contrat").isEqualTo(201);
        String id = objectMapper.readTree(inactif.getResponse().getContentAsString()).get("id").asText();
        MvcResult reactive = mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/reactiver", id), terrain)).andReturn();
        assertThat(reactive.getResponse().getStatus()).as("réactivation sans contrat").isEqualTo(400);
    }

    @Test
    void un_site_se_desactive_avec_un_motif_trace_et_ne_se_supprime_pas() throws Exception {
        String id = objectMapper.readTree(creer(siteJson(PREFIXE + "H", null, null, true)).getResponse().getContentAsString())
                .get("id").asText();

        assertThat(mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/desactiver", id), terrain)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"court\"}"))
                .andReturn().getResponse().getStatus()).as("motif trop court").isEqualTo(400);

        MvcResult r = mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/desactiver", id), terrain)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"fin de la prestation chez le client\"}")).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        JsonNode site = objectMapper.readTree(r.getResponse().getContentAsString());
        assertThat(site.get("actif").asBoolean()).isFalse();
        assertThat(site.get("motifDesactivation").asText()).isEqualTo("fin de la prestation chez le client");

        Document audit = mongoTemplate.findOne(new Query(Criteria.where("objetType").is("SITE_CLIENT").and("objetId").is(id)),
                Document.class, "journal_audit");
        assertThat(audit).isNotNull();
        assertThat(audit.getString("action")).isEqualTo("DESACTIVATION");

        MvcResult liste = mockMvc.perform(avec(get("/api/referentiels/sites").param("q", PREFIXE + "H"), terrain)).andReturn();
        assertThat(objectMapper.readTree(liste.getResponse().getContentAsString()).get("content"))
                .as("sélecteurs : sites actifs seulement par défaut").isEmpty();

        assertThat(mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/reactiver", id), terrain))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
        SiteClient relu = mongoTemplate.findById(id, SiteClient.class);
        assertThat(relu.isActif()).isTrue();
        assertThat(relu.getMotifDesactivation()).isNull();
        assertThat(relu.getVersion()).isEqualTo(2L);
    }

    @Test
    void superviseur_doit_etre_une_fiche_du_personnel() throws Exception {
        String json = siteJson(PREFIXE + "I", null, null, true).replace("\"actif\":true", "\"actif\":true,\"superviseurId\":\"fiche-inexistante\"");
        MvcResult r = creer(json);
        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(r.getResponse().getContentAsString()).contains("Superviseur inconnu");
    }
}
