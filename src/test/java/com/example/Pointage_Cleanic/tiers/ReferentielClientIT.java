package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.commercial.SiteContrat;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Référentiel client vu des autres modules (lot 1 / 1f, critère 2), sécurité active : la fiche site
 * (B4) ; le bon de sortie et le chantier lisent le référentiel (écritures par id : {@code TiersStockIT}, B5). Un client créé au Commercial se choisit dans la fiche site par son identifiant ; la raison
 * sociale du site est recopiée par le serveur (jamais prise de la requête, ancienne valeur gardée
 * en {@code raisonSocialeOrigine}) ; client inconnu ou désactivé, contrat d'un autre client ou non
 * en cours : 400 (le contrat se pose sur un site existant, listé par le contrat) ; l'import Excel rattache une raison sociale à une seule fiche, sinon rien.
 */
class ReferentielClientIT extends SecuriteITBase {

    private static final String PREFIXE = "RefClient IT ";
    private static final String CODE = "REFCLI-";

    private String commercial;
    private String terrain;
    private String clientId;

    @BeforeEach
    void preparer() throws Exception {
        nettoyer();
        commercial = jetonCompte("commercial.refcli-it@cleanic.sn",
                Map.of("commercial.clients", NiveauDroit.TOUT), Set.of());
        terrain = jetonCompte("terrain.refcli-it@cleanic.sn",
                Map.of("terrain.sitesClients", NiveauDroit.SAISIE), Set.of());
        clientId = creerClient(PREFIXE + "Banque Atlantique");
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), SiteClient.class);
        mongoTemplate.remove(new Query(Criteria.where("clientRaisonSociale").regex("^" + PREFIXE)), ContratClient.class);
        mongoTemplate.remove(new Query(Criteria.where("raisonSociale").regex("^" + PREFIXE)), Client.class);
    }

    private String creerClient(String raison) throws Exception {
        MvcResult r = mockMvc.perform(avec(post("/api/commercial/clients"), commercial)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("raisonSociale", raison, "statut", "CLIENT")))).andReturn();
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(201);
        return json(r).get("id").asText();
    }

    private String contrat(String client, StatutContrat statut, String siteId) {
        return mongoTemplate.insert(ContratClient.builder().clientId(client).clientRaisonSociale(PREFIXE + "contrat")
                .statut(statut).sites(new java.util.ArrayList<>(java.util.List.of(
                        SiteContrat.builder().siteId(siteId).siteNom("Site").build()))).build()).getId();
    }

    private MvcResult modifierSite(String id, Map<String, String> champs) throws Exception {
        return envoyer(HttpMethod.PUT, "/api/terrain/sites-clients/" + id, siteJson(CODE + "E", champs));
    }

    private static String siteJson(String code, Map<String, String> champs) {
        StringBuilder extra = new StringBuilder();
        champs.forEach((k, v) -> extra.append(",\"").append(k).append("\":\"").append(v).append('"'));
        return """
                {"code":"%s","nom":"Site %s","adresse":"Rue 1","ville":"Dakar","frequencePassage":"QUOTIDIEN",
                 "contactPrincipal":{"nom":"Contact"},"actif":true%s}
                """.formatted(code, code, extra);
    }

    private MvcResult envoyer(HttpMethod methode, String url, String json) throws Exception {
        MockMultipartFile part = new MockMultipartFile("site", "site.json", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8));
        return mockMvc.perform(avec(multipart(methode, url).file(part), terrain)).andReturn();
    }

    private MvcResult creerSite(String code, Map<String, String> champs) throws Exception {
        return envoyer(HttpMethod.POST, "/api/terrain/sites-clients", siteJson(code, champs));
    }

    private JsonNode json(MvcResult r) throws Exception {
        return objectMapper.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private int statut(MvcResult r) {
        return r.getResponse().getStatus();
    }

    @Test
    void un_client_cree_au_commercial_se_choisit_dans_la_fiche_site() throws Exception {
        MvcResult lu = mockMvc.perform(avec(get("/api/referentiels/clients").param("q", "Banque Atlantique"), terrain)).andReturn();
        assertThat(statut(lu)).as("le Terrain lit le référentiel client").isEqualTo(200);
        assertThat(json(lu).get("content").findValuesAsText("id")).contains(clientId);
        for (String cle : new String[]{"stock.bonsSortie", "stock.chantiers"}) {
            String stock = jetonCompte(cle.replace('.', '-') + ".refcli-it@cleanic.sn", Map.of(cle, NiveauDroit.SAISIE), Set.of());
            MvcResult r = mockMvc.perform(avec(get("/api/referentiels/clients").param("q", "Banque Atlantique"), stock)).andReturn();
            assertThat(statut(r)).as("bon de sortie et chantier lisent le référentiel client : " + cle).isEqualTo(200);
            assertThat(json(r).get("content").findValuesAsText("id")).contains(clientId);
        }

        MvcResult cree = creerSite(CODE + "A", Map.of("clientId", clientId, "raisonSociale", "PIRATE"));
        assertThat(statut(cree)).as(cree.getResponse().getContentAsString()).isEqualTo(201);
        assertThat(json(cree).get("raisonSociale").asText()).as("lue dans la fiche client").isEqualTo(PREFIXE + "Banque Atlantique");
        assertThat(json(cree).get("raisonSocialeOrigine").isNull()).isTrue();

        MvcResult sansClient = creerSite(CODE + "B", Map.of("raisonSociale", "Texte seul"));
        assertThat(statut(sansClient)).isEqualTo(201);
        assertThat(json(sansClient).get("raisonSociale").isNull()).as("aucun texte seul pris de la requête").isTrue();

        MvcResult desactivation = mockMvc.perform(avec(post("/api/commercial/clients/{id}/desactiver", clientId), commercial)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"fin de la relation\"}")).andReturn();
        assertThat(statut(desactivation)).as("client d'un site actif").isEqualTo(409);
    }

    @Test
    void client_inconnu_ou_desactive_et_contrat_controles() throws Exception {
        assertThat(statut(creerSite(CODE + "C", Map.of("clientId", "inconnu")))).isEqualTo(400);

        String autre = creerClient(PREFIXE + "Sonatel");
        mockMvc.perform(avec(post("/api/commercial/clients/{id}/desactiver", autre), commercial)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"client parti en 2026\"}")).andReturn();
        MvcResult desactive = creerSite(CODE + "D", Map.of("clientId", autre));
        assertThat(statut(desactive)).isEqualTo(400);
        assertThat(desactive.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("désactivé");

        String site = json(creerSite(CODE + "E", Map.of("clientId", clientId))).get("id").asText();
        String duClient = contrat(clientId, StatutContrat.EN_COURS, site);
        String dAutre = contrat(autre, StatutContrat.EN_COURS, site);
        String brouillon = contrat(clientId, StatutContrat.BROUILLON, site);
        assertThat(statut(modifierSite(site, Map.of("clientId", "", "contratClientId", duClient))))
                .as("contrat sans client").isEqualTo(400);
        assertThat(statut(modifierSite(site, Map.of("clientId", clientId, "contratClientId", dAutre))))
                .as("contrat d'un autre client").isEqualTo(400);
        assertThat(statut(modifierSite(site, Map.of("clientId", clientId, "contratClientId", brouillon))))
                .as("contrat non en cours").isEqualTo(400);
        assertThat(statut(modifierSite(site, Map.of("clientId", clientId, "contratClientId", "inconnu")))).isEqualTo(400);
        assertThat(statut(modifierSite(site, Map.of("clientId", clientId, "contratClientId", duClient)))).isEqualTo(200);
    }

    @Test
    void un_site_ancien_rattache_garde_sa_raison_sociale_d_origine() throws Exception {
        String id = mongoTemplate.insert(SiteClient.builder().code(CODE + "J").nom("Ancien").raisonSociale("BANQUE ATL.")
                .adresse("Rue 2").ville("Dakar").actif(true).build()).getId();
        MvcResult maj = envoyer(HttpMethod.PUT, "/api/terrain/sites-clients/" + id,
                siteJson(CODE + "J", Map.of("clientId", clientId)));
        assertThat(statut(maj)).as(maj.getResponse().getContentAsString()).isEqualTo(200);
        assertThat(json(maj).get("raisonSociale").asText()).isEqualTo(PREFIXE + "Banque Atlantique");
        assertThat(json(maj).get("raisonSocialeOrigine").asText()).isEqualTo("BANQUE ATL.");
    }

    @Test
    void l_import_rattache_une_raison_sociale_a_une_seule_fiche() throws Exception {
        MvcResult unique = mockMvc.perform(avec(get("/api/referentiels/clients/resoudre")
                .param("raisonSociale", "  refclient it BANQUE  atlantique "), terrain)).andReturn();
        assertThat(statut(unique)).isEqualTo(200);
        assertThat(json(unique).get("statut").asText()).isEqualTo("UNIQUE");
        assertThat(json(unique).get("client").get("id").asText()).isEqualTo(clientId);

        MvcResult aucun = mockMvc.perform(avec(get("/api/referentiels/clients/resoudre")
                .param("raisonSociale", PREFIXE + "Inconnue"), terrain)).andReturn();
        assertThat(json(aucun).get("statut").asText()).isEqualTo("AUCUN");

        // Deux fiches actives de même raison sociale normalisée (cas de reprise non encore tranché).
        for (String code : new String[]{"REFCLI-X1", "REFCLI-X2"}) {
            mongoTemplate.insert(Client.builder().code(code).raisonSociale(PREFIXE + "Doublon")
                    .raisonSocialeNormalisee("refclient it doublon").actif(true).build());
        }
        MvcResult plusieurs = mockMvc.perform(avec(get("/api/referentiels/clients/resoudre")
                .param("raisonSociale", PREFIXE + "Doublon"), terrain)).andReturn();
        assertThat(json(plusieurs).get("statut").asText()).isEqualTo("PLUSIEURS");
        assertThat(json(plusieurs).get("client").isNull()).isTrue();

        assertThat(statut(mockMvc.perform(get("/api/referentiels/clients/resoudre").param("raisonSociale", "x"))
                .andReturn())).isEqualTo(401);
    }
}
