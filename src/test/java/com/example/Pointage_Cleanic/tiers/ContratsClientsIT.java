package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.config.OutboxDeTest;
import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.pieces.StatutPiece;
import com.example.Pointage_Cleanic.Enum.pieces.TypePiece;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.pieces.LignePieceRegistre;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.evenements.DispatcherEvenements;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Contrat client minimal (lot 1 / 1f, B3), sécurité active : pièce {@code CTR} numérotée à la
 * validation (VALIDATION {@code commercial.contrats}), client et sites lus par identifiant avec
 * instantanés écrits par le serveur, montant sous {@code CA_SITES}, fin et annulation motivées,
 * abandon du brouillon, périmètre ; un contrat en cours bloque la désactivation du client.
 */
class ContratsClientsIT extends SecuriteITBase {

    private static final String PREFIXE = "Contrats IT ";

    @Autowired private DispatcherEvenements dispatcher;

    private String saisie;
    private String saisieCa;
    private String validation;
    private String clientId;
    private String siteA;
    private String siteB;

    @BeforeEach
    void preparer() {
        nettoyer();
        saisie = jetonCompte("saisie.ctr-it@cleanic.sn", Map.of("commercial.contrats", NiveauDroit.SAISIE), Set.of());
        saisieCa = jetonCompte("saisieca.ctr-it@cleanic.sn", Map.of("commercial.contrats", NiveauDroit.SAISIE),
                Set.of(DroitSensible.CA_SITES));
        validation = jetonCompte("valid.ctr-it@cleanic.sn",
                Map.of("commercial.contrats", NiveauDroit.VALIDATION, "commercial.clients", NiveauDroit.TOUT),
                Set.of(DroitSensible.CA_SITES));
        clientId = mongoTemplate.insert(Client.builder().code("CTRIT-CLI").raisonSociale(PREFIXE + "Orange")
                .raisonSocialeNormalisee("contrats it orange").actif(true).build()).getId();
        siteA = mongoTemplate.insert(SiteClient.builder().code("CTRIT-A").nom("Siège Orange").clientId(clientId)
                .actif(true).build()).getId();
        siteB = mongoTemplate.insert(SiteClient.builder().code("CTRIT-B").nom("Agence Plateau").actif(true).build()).getId();
    }

    @AfterEach
    void nettoyer() {
        List<ContratClient> contrats = mongoTemplate.find(new Query(Criteria.where("clientRaisonSociale").regex("^" + PREFIXE)),
                ContratClient.class);
        contrats.forEach(c -> mongoTemplate.remove(new Query(Criteria.where("pieceId").is(c.getId())), LignePieceRegistre.class));
        mongoTemplate.remove(new Query(Criteria.where("clientRaisonSociale").regex("^" + PREFIXE)), ContratClient.class);
        mongoTemplate.remove(new Query(Criteria.where("raisonSociale").regex("^" + PREFIXE)), Client.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^CTRIT-")), SiteClient.class);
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

    private Map<String, Object> corps(Object... paires) {
        Map<String, Object> m = new HashMap<>();
        m.put("clientId", clientId);
        m.put("sites", List.of(Map.of("siteId", siteA, "effectifPrevu", 4), Map.of("siteId", siteB, "effectifPrevu", 2)));
        m.put("prestations", "Nettoyage quotidien des bureaux");
        m.put("dateDebut", "2027-01-01");
        m.put("dureeMois", 12);
        m.put("reconductionTacite", true);
        for (int i = 0; i < paires.length; i += 2) {
            m.put((String) paires[i], paires[i + 1]);
        }
        return m;
    }

    private JsonNode creer(String jeton, Map<String, Object> corps) throws Exception {
        MvcResult r = appel(post("/api/commercial/contrats"), jeton, corps);
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(201);
        return json(r);
    }

    @Test
    void brouillon_puis_validation_numerotee_instantanes_ecrits_par_le_serveur() throws Exception {
        JsonNode b = creer(saisie, corps("clientRaisonSociale", "PIRATE", "numero", "CTR-1999-9999", "statut", "EN_COURS"));
        assertThat(b.get("statut").asText()).isEqualTo("BROUILLON");
        assertThat(b.get("numero").isNull()).as("numéro attribué à la validation").isTrue();
        assertThat(b.get("libelleNumero").asText()).startsWith("BROUILLON-");
        assertThat(b.get("clientRaisonSociale").asText()).as("instantané lu dans le client").isEqualTo(PREFIXE + "Orange");
        assertThat(b.get("sites").findValuesAsText("siteNom")).containsExactly("Siège Orange", "Agence Plateau");
        String id = b.get("id").asText();

        assertThat(appel(post("/api/commercial/contrats/{id}/valider", id), saisie, null).getResponse().getStatus())
                .as("SAISIE ne valide pas").isEqualTo(403);
        MvcResult v = appel(post("/api/commercial/contrats/{id}/valider", id), validation, null);
        assertThat(v.getResponse().getStatus()).as(v.getResponse().getContentAsString()).isEqualTo(200);
        assertThat(json(v).get("statut").asText()).isEqualTo("EN_COURS");
        assertThat(json(v).get("numero").asText()).matches("CTR-" + Year.now().getValue() + "-\\d{4}");
        assertThat(json(v).get("valideParNom").asText()).isNotBlank();

        MvcResult modif = appel(put("/api/commercial/contrats/{id}", id), saisie, corps());
        assertThat(modif.getResponse().getStatus()).as("contrat en cours non modifiable").isEqualTo(409);
        assertThat(appel(post("/api/commercial/contrats/{id}/valider", id), validation, null).getResponse().getStatus())
                .isEqualTo(409);

        OutboxDeTest.traiterJusquaEpuisement(dispatcher);
        LignePieceRegistre ligne = mongoTemplate.findOne(new Query(Criteria.where("pieceId").is(id)), LignePieceRegistre.class);
        assertThat(ligne.getType()).isEqualTo(TypePiece.CTR);
        assertThat(ligne.getStatut()).isEqualTo(StatutPiece.VALIDEE);
    }

    @Test
    void client_et_sites_controles_par_le_serveur() throws Exception {
        assertThat(appel(post("/api/commercial/contrats"), saisie, corps("clientId", "inconnu")).getResponse().getStatus())
                .isEqualTo(400);
        assertThat(appel(post("/api/commercial/contrats"), saisie, corps("clientId", null)).getResponse().getStatus())
                .isEqualTo(400);
        assertThat(appel(post("/api/commercial/contrats"), saisie,
                corps("sites", List.of(Map.of("siteId", "inconnu")))).getResponse().getStatus()).isEqualTo(400);
        assertThat(appel(post("/api/commercial/contrats"), saisie,
                corps("sites", List.of(Map.of("siteId", siteA), Map.of("siteId", siteA)))).getResponse().getStatus())
                .as("site en double").isEqualTo(400);

        String autreClient = mongoTemplate.insert(Client.builder().code("CTRIT-CLI2").raisonSociale(PREFIXE + "Free")
                .raisonSocialeNormalisee("contrats it free").actif(true).build()).getId();
        MvcResult autre = appel(post("/api/commercial/contrats"), saisie, corps("clientId", autreClient,
                "sites", List.of(Map.of("siteId", siteA))));
        assertThat(autre.getResponse().getStatus()).as("site d'un autre client").isEqualTo(400);

        Client c = mongoTemplate.findById(autreClient, Client.class);
        c.setActif(false);
        mongoTemplate.save(c);
        assertThat(appel(post("/api/commercial/contrats"), saisie, corps("clientId", autreClient,
                "sites", List.of(Map.of("siteId", siteB)))).getResponse().getStatus()).as("client désactivé").isEqualTo(400);

        String sansSite = creer(saisie, corps("sites", List.of())).get("id").asText();
        assertThat(appel(post("/api/commercial/contrats/{id}/valider", sansSite), validation, null).getResponse().getStatus())
                .as("validation sans site").isEqualTo(400);
    }

    @Test
    void montant_sous_ca_sites() throws Exception {
        MvcResult refus = appel(post("/api/commercial/contrats"), saisie, corps("montantMensuelHt", 1_500_000));
        assertThat(refus.getResponse().getStatus()).isEqualTo(403);
        assertThat(json(refus).get("error").asText()).isEqualTo("CHAMP_SENSIBLE");

        String id = creer(saisieCa, corps("montantMensuelHt", 1_500_000)).get("id").asText();
        JsonNode masque = json(appel(get("/api/commercial/contrats/{id}", id), saisie, null));
        assertThat(masque.get("montantMensuelHt").isNull()).isTrue();
        assertThat(masque.get("_masques").toString()).contains("montantMensuelHt");
        assertThat(json(appel(get("/api/commercial/contrats/{id}", id), saisieCa, null)).get("montantMensuelHt").asLong())
                .isEqualTo(1_500_000);

        MvcResult modif = appel(put("/api/commercial/contrats/{id}", id), saisie, corps("prestations", "Vitrerie"));
        assertThat(modif.getResponse().getStatus()).as("montant absent conservé").isEqualTo(200);
        assertThat(mongoTemplate.findById(id, ContratClient.class).getMontantMensuelHt()).isEqualTo(1_500_000);
    }

    @Test
    void fin_annulation_abandon_et_blocage_du_client() throws Exception {
        String a = creer(saisie, corps()).get("id").asText();
        appel(post("/api/commercial/contrats/{id}/valider", a), validation, null);

        MvcResult desactivation = appel(post("/api/commercial/clients/{id}/desactiver", clientId), validation,
                Map.of("motif", "Client parti à la concurrence"));
        assertThat(desactivation.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(desactivation).get("message").asText()).contains("1 contrat(s) en cours");

        assertThat(appel(post("/api/commercial/contrats/{id}/terminer", a), validation, Map.of("motif", "court"))
                .getResponse().getStatus()).isEqualTo(400);
        assertThat(appel(post("/api/commercial/contrats/{id}/terminer", a), validation,
                Map.of("motif", "Fin de la période contractuelle", "dateFin", "2026-06-01")).getResponse().getStatus())
                .as("fin avant le début").isEqualTo(400);
        MvcResult fin = appel(post("/api/commercial/contrats/{id}/terminer", a), validation,
                Map.of("motif", "Fin de la période contractuelle", "dateFin", "2027-12-31"));
        assertThat(fin.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(fin).get("statut").asText()).isEqualTo("TERMINE");
        assertThat(json(fin).get("dateFin").asText()).isEqualTo("2027-12-31");

        String b = creer(saisie, corps()).get("id").asText();
        appel(post("/api/commercial/contrats/{id}/valider", b), validation, null);
        MvcResult annule = appel(post("/api/commercial/contrats/{id}/annuler", b), validation,
                Map.of("motif", "Saisi deux fois par erreur"));
        assertThat(json(annule).get("statut").asText()).isEqualTo("ANNULE");
        assertThat(json(annule).get("motifAnnulation").asText()).isEqualTo("Saisi deux fois par erreur");
        assertThat(json(annule).get("numero").asText()).as("numéro conservé").startsWith("CTR-");

        String c = creer(saisie, corps()).get("id").asText();
        assertThat(appel(post("/api/commercial/contrats/{id}/annuler", c), validation, Map.of("motif", "Brouillon inutile ici"))
                .getResponse().getStatus()).as("un brouillon s'abandonne").isEqualTo(409);
        MvcResult abandon = appel(post("/api/commercial/contrats/{id}/abandonner", c), saisie, null);
        assertThat(json(abandon).get("statut").asText()).isEqualTo("ABANDONNE");
        assertThat(mongoTemplate.exists(new Query(Criteria.where("_id").is(c)), ContratClient.class))
                .as("conservé, jamais supprimé").isTrue();

        assertThat(appel(post("/api/commercial/clients/{id}/desactiver", clientId), validation,
                Map.of("motif", "Client parti à la concurrence")).getResponse().getStatus())
                .as("sites encore actifs, plus de contrat en cours").isEqualTo(409);
    }

    @Test
    void perimetre_liste_et_fiche_et_droits() throws Exception {
        String id = creer(saisie, corps("sites", List.of(Map.of("siteId", siteA)))).get("id").asText();

        Compte limite = compte("limite.ctr-it@cleanic.sn", profilDeTest(Map.of("commercial.contrats", NiveauDroit.LECTURE), Set.of()));
        limite.getPerimetre().setSiteIds(List.of(siteB));
        mongoTemplate.save(limite);
        serviceDroits.invaliderTout();
        String jetonLimite = jeton(limite);
        assertThat(json(appel(get("/api/commercial/contrats").param("clientId", clientId), jetonLimite, null))
                .get("totalElements").asLong()).isZero();
        assertThat(appel(get("/api/commercial/contrats/{id}", id), jetonLimite, null).getResponse().getStatus()).isEqualTo(404);
        assertThat(json(appel(get("/api/commercial/contrats").param("clientId", clientId), saisie, null))
                .get("totalElements").asLong()).isEqualTo(1);

        assertThat(mockMvc.perform(get("/api/commercial/contrats")).andReturn().getResponse().getStatus()).isEqualTo(401);
        String clientsSeul = jetonCompte("clients.ctr-it@cleanic.sn", Map.of("commercial.clients", NiveauDroit.TOUT), Set.of());
        assertThat(appel(get("/api/commercial/contrats"), clientsSeul, null).getResponse().getStatus()).isEqualTo(403);

        MvcResult direction = appel(post("/api/commercial/contrats/{id}/valider", id), jetonDirectrice(), null);
        assertThat(direction.getResponse().getStatus()).as("Direction : VALIDATION (décision du 17/12)").isEqualTo(200);
        String rc = jeton(compte("rc.ctr-it@cleanic.sn", profil("RESPONSABLE_COMMERCIAL")));
        assertThat(appel(post("/api/commercial/contrats/{id}/terminer", id), rc,
                Map.of("motif", "Fin de la période contractuelle", "dateFin", "2027-06-30"))
                .getResponse().getStatus()).isEqualTo(200);
    }
}
