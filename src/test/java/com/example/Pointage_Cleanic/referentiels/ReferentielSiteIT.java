package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.commercial.SiteContrat;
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
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpMethod;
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
 * B3 : une fiche du Personnel s'affecte à ce site par son {@code siteId} ; un libellé inconnu est
 * refusé ; le périmètre du compte s'applique par {@code siteId}.
 */
class ReferentielSiteIT extends SecuriteITBase {

    private static final String PREFIXE = "REFSITE-";

    @Autowired
    private ParametreService parametres;

    private String terrain;
    private String clientId;
    private String contratId;

    @BeforeEach
    void preparer() {
        nettoyer();
        terrain = jetonCompte("terrain.refsite@cleanic.sn", Map.of("terrain.sitesClients", NiveauDroit.SAISIE), Set.of());
        clientId = mongoTemplate.insert(Client.builder().code(PREFIXE + "CLI").raisonSociale(PREFIXE + "Client")
                .raisonSocialeNormalisee("refsite client").actif(true).build()).getId();
        contratId = mongoTemplate.insert(ContratClient.builder().clientId(clientId).clientRaisonSociale(PREFIXE + "Client")
                .statut(StatutContrat.EN_COURS).build()).getId();
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + PREFIXE)), SiteClient.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + PREFIXE)), Client.class);
        mongoTemplate.remove(new Query(Criteria.where("clientRaisonSociale").regex("^" + PREFIXE)), ContratClient.class);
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

    private MvcResult modifier(String id, String json) throws Exception {
        MockMultipartFile part = new MockMultipartFile("site", "site.json", MediaType.APPLICATION_JSON_VALUE, json.getBytes());
        return mockMvc.perform(avec(multipart(HttpMethod.PUT, "/api/terrain/sites-clients/" + id).file(part), terrain)).andReturn();
    }

    private void listerDansContrat(String siteId) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(contratId)),
                new Update().push("sites", SiteContrat.builder().siteId(siteId).siteNom("Site").build()), ContratClient.class);
    }

    private String id(MvcResult r) throws Exception {
        return objectMapper.readTree(r.getResponse().getContentAsString()).get("id").asText();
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
        assertThat(creer(siteJson(PREFIXE + "D", clientId, null, true)).getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    void contrat_obligatoire_pour_un_site_actif_quand_le_parametre_est_active() throws Exception {
        activer(DefinitionsParametres.Site.CONTRAT_OBLIGATOIRE);
        assertThat(creer(siteJson(PREFIXE + "E", null, null, true)).getResponse().getStatus()).isEqualTo(400);

        MvcResult inactif = creer(siteJson(PREFIXE + "G", clientId, null, false));
        assertThat(inactif.getResponse().getStatus()).as("un site inactif n'exige pas de contrat").isEqualTo(201);
        String id = id(inactif);
        MvcResult reactive = mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/reactiver", id), terrain)).andReturn();
        assertThat(reactive.getResponse().getStatus()).as("réactivation sans contrat").isEqualTo(400);

        // Parcours quand le contrat est obligatoire : site créé inactif, listé dans le contrat,
        // contrat posé sur la fiche, puis réactivation.
        listerDansContrat(id);
        assertThat(modifier(id, siteJson(PREFIXE + "G", clientId, contratId, false)).getResponse().getStatus()).isEqualTo(200);
        assertThat(mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/reactiver", id), terrain))
                .andReturn().getResponse().getStatus()).as("réactivation avec un contrat qui liste le site").isEqualTo(200);
    }

    @Test
    void le_contrat_se_pose_apres_la_creation_et_doit_lister_le_site() throws Exception {
        MvcResult creation = creer(siteJson(PREFIXE + "K", clientId, contratId, true));
        assertThat(creation.getResponse().getStatus()).as("création avec un contrat").isEqualTo(400);
        assertThat(creation.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("après la création du site");

        String id = id(creer(siteJson(PREFIXE + "K", clientId, null, true)));
        MvcResult horsContrat = modifier(id, siteJson(PREFIXE + "K", clientId, contratId, true));
        assertThat(horsContrat.getResponse().getStatus()).isEqualTo(400);
        assertThat(objectMapper.readTree(horsContrat.getResponse().getContentAsString()).get("error").asText())
                .isEqualTo("SITE_HORS_CONTRAT");

        listerDansContrat(id);
        assertThat(modifier(id, siteJson(PREFIXE + "K", clientId, contratId, true)).getResponse().getStatus())
                .as("contrat qui liste le site").isEqualTo(200);

        // Réactivation : le contrat posé doit toujours lister le site.
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(id)), new Update().set("actif", false), SiteClient.class);
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(contratId)), new Update().set("sites", List.of()),
                ContratClient.class);
        MvcResult reactivation = mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/reactiver", id), terrain)).andReturn();
        assertThat(reactivation.getResponse().getStatus()).isEqualTo(400);
        assertThat(objectMapper.readTree(reactivation.getResponse().getContentAsString()).get("error").asText())
                .isEqualTo("SITE_HORS_CONTRAT");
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
    void une_fiche_rh_s_affecte_au_site_par_son_siteId() throws Exception {
        String id = objectMapper.readTree(creer(siteJson(PREFIXE + "RH", null, null, true)).getResponse().getContentAsString())
                .get("id").asText();
        mongoTemplate.remove(new Query(Criteria.where("matricule").regex("^REFSITE-")), "dossiers_employes");
        String rh = jetonCompte("rh.saisie.refsite@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.SAISIE), Set.of());

        MvcResult cree = mockMvc.perform(avec(multipart("/api/gestion-personnel/employes").file(dossier(
                "REFSITE-M1", "7101", "{\"siteId\":\"" + id + "\",\"site\":\"libellé du client ignoré\"}")), rh)).andReturn();
        assertThat(cree.getResponse().getStatus()).as(cree.getResponse().getContentAsString()).isEqualTo(201);
        JsonNode fiche = objectMapper.readTree(cree.getResponse().getContentAsString());
        assertThat(fiche.get("affectations").get(0).get("siteId").asText()).isEqualTo(id);
        assertThat(fiche.get("affectations").get(0).get("site").asText()).as("nom du référentiel").isEqualTo("Site " + PREFIXE + "RH");
        assertThat(fiche.get("siteAffecte").asText()).isEqualTo("Site " + PREFIXE + "RH");

        MvcResult inconnu = mockMvc.perform(avec(multipart("/api/gestion-personnel/employes").file(dossier(
                "REFSITE-M2", "7102", "{\"site\":\"Site jamais créé\"}")), rh)).andReturn();
        assertThat(inconnu.getResponse().getStatus()).isEqualTo(400);
        assertThat(inconnu.getResponse().getContentAsString()).contains("introuvable dans le");

        // Périmètre par siteId : un compte limité à ce site voit la fiche, un compte limité ailleurs non.
        String autreSite = objectMapper.readTree(creer(siteJson(PREFIXE + "AUTRE", null, null, true)).getResponse()
                .getContentAsString()).get("id").asText();
        String dansPerimetre = jetonPerimetre("perim.in.refsite@cleanic.sn", List.of(id));
        String horsPerimetre = jetonPerimetre("perim.out.refsite@cleanic.sn", List.of(autreSite));
        String ficheId = fiche.get("id").asText();
        assertThat(mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", ficheId), dansPerimetre))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", ficheId), horsPerimetre))
                .andReturn().getResponse().getStatus()).isEqualTo(404);
        mongoTemplate.remove(new Query(Criteria.where("matricule").regex("^REFSITE-")), "dossiers_employes");
    }

    private static MockMultipartFile dossier(String matricule, String agentId, String affectation) {
        String json = "{\"matricule\":\"" + matricule + "\",\"agentId\":\"" + agentId
                + "\",\"nom\":\"Essai\",\"prenom\":\"Référentiel\",\"statut\":\"ACTIF\",\"affectations\":[" + affectation + "]}";
        return new MockMultipartFile("dossier", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String jetonPerimetre(String email, List<String> sites) {
        var c = compte(email, profilDeTest(Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of()));
        c.getPerimetre().setSiteIds(new java.util.ArrayList<>(sites));
        mongoTemplate.save(c);
        serviceDroits.invaliderTout();
        return jeton(mongoTemplate.findById(c.getId(), com.example.Pointage_Cleanic.entities.comptes.Compte.class));
    }

    @Test
    void superviseur_doit_etre_une_fiche_du_personnel() throws Exception {
        String json = siteJson(PREFIXE + "I", null, null, true).replace("\"actif\":true", "\"actif\":true,\"superviseurId\":\"fiche-inexistante\"");
        MvcResult r = creer(json);
        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(r.getResponse().getContentAsString()).contains("Superviseur inconnu");
    }
}
