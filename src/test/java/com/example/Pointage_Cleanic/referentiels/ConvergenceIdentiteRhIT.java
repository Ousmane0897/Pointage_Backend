package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CritereEvaluation;
import com.example.Pointage_Cleanic.entities.rh.GrilleEvaluation;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.jayway.jsonpath.JsonPath;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1d-2, catégorie B (RH) : l'identité d'une personne n'est jamais prise de la requête. L'id reçu est
 * validé (400 si aucune fiche), nom et matricule sont recopiés depuis la fiche du Personnel ; les
 * validateurs et auteurs sont le compte connecté. Sécurité active (vrais jetons).
 */
class ConvergenceIdentiteRhIT extends SecuriteITBase {

    private static final String DOSSIERS = "dossiers_employes";
    private static final String RH = "/api/developpement-rh";

    private String jetonRh;
    private String compteRhId;

    @BeforeEach
    void preparer() {
        nettoyer();
        mongoTemplate.getCollection(DOSSIERS).insertMany(List.of(
                fiche("cv-awa", "CV-001", "Ndiaye", "Awa", "Exploitation", "Agent"),
                fiche("cv-moussa", "CV-002", "Diop", "Moussa", "Ressources humaines", "Responsable RH"),
                fiche("cv-chef", "CV-003", "Fall", "Ibou", "Exploitation", "Chef d'équipe")));
        // Le compte RH est relié à la fiche de Moussa Diop (même nom sur le compte, avant comme après 1d-2 / B4).
        Compte c = compte("rh.convergence@exemple.test", profilDeTest(Map.of(
                "rh.sanctions", NiveauDroit.TOUT, "rh.formations", NiveauDroit.TOUT,
                "rh.evaluations", NiveauDroit.TOUT, "rh.calculBulletin", NiveauDroit.TOUT), Set.of()));
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(c.getId())),
                Update.update("employeId", "cv-moussa").set("prenom", "Moussa").set("nom", "Diop"), Compte.class);
        compteRhId = c.getId();
        jetonRh = jeton(mongoTemplate.findById(c.getId(), Compte.class));
        mongoTemplate.save(GrilleEvaluation.builder().id("cv-grille").titre("Grille CV").actif(true)
                .criteres(List.of(CritereEvaluation.builder().code("Q").libelle("Qualité").poids(1).build())).build());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("_id", new Document("$regex", "^cv-")));
        for (String collection : List.of("sanctions", "besoins_formation", "evaluations_periodiques", "formations",
                "sessions_formation", "participations_formation", "bulletins_paie")) {
            mongoTemplate.getCollection(collection).deleteMany(new Document("employeId", new Document("$regex", "^cv-")));
        }
        mongoTemplate.getCollection("formations").deleteMany(new Document("titre", new Document("$regex", "^CV ")));
        mongoTemplate.getCollection("sessions_formation").deleteMany(new Document("lieu", "CV"));
        mongoTemplate.getCollection("grilles_evaluation").deleteMany(new Document("_id", "cv-grille"));
    }

    private static Document fiche(String id, String matricule, String nom, String prenom, String departement, String poste) {
        return new Document("_id", id).append("matricule", matricule).append("nom", nom).append("prenom", prenom)
                .append("departement", departement).append("poste", poste).append("statut", "ACTIF").append("version", 0L);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String corps) {
        return avec(req, jetonRh).contentType(MediaType.APPLICATION_JSON).content(corps);
    }

    private String creer(MockHttpServletRequestBuilder req, String corps) throws Exception {
        String reponse = mockMvc.perform(json(req, corps)).andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(reponse, "$.id");
    }

    @Test
    void sanction_identite_de_la_fiche_auteur_du_jeton_et_400_si_fiche_inconnue() throws Exception {
        String id = creer(post(RH + "/sanctions"), """
                {"employeId":"cv-awa","matricule":"FAUX","nom":"Faux","prenom":"Nom","departement":"Autre",
                 "creeParId":"pirate","creeParNom":"Pirate",
                 "type":"AVERTISSEMENT","motif":"Retards","dateFaits":"2026-12-01","dateSanction":"2026-12-05"}""");
        mockMvc.perform(avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(RH + "/sanctions/{id}", id), jetonRh))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matricule").value("CV-001"))
                .andExpect(jsonPath("$.nom").value("Ndiaye"))
                .andExpect(jsonPath("$.prenom").value("Awa"))
                .andExpect(jsonPath("$.departement").value("Exploitation"))
                .andExpect(jsonPath("$.creeParId").value(compteRhId))
                .andExpect(jsonPath("$.creeParNom").value("Moussa Diop"));
        // La modification ne réécrit pas l'identité
        mockMvc.perform(json(put(RH + "/sanctions/{id}", id), """
                        {"nom":"Autre","matricule":"X","motif":"Retards répétés"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Ndiaye"))
                .andExpect(jsonPath("$.matricule").value("CV-001"))
                .andExpect(jsonPath("$.motif").value("Retards répétés"));
        mockMvc.perform(json(post(RH + "/sanctions"), """
                        {"employeId":"cv-inconnu","type":"AVERTISSEMENT","motif":"x","dateSanction":"2026-12-05"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        mockMvc.perform(json(post(RH + "/sanctions"), """
                        {"nom":"Sans id","type":"AVERTISSEMENT","motif":"x","dateSanction":"2026-12-05"}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void besoin_de_formation_identite_de_la_fiche_et_400_si_fiche_inconnue() throws Exception {
        mockMvc.perform(json(post(RH + "/formations/besoins"), """
                        {"employeId":"cv-awa","nom":"Faux","prenom":"Nom","matricule":"FAUX","departement":"Autre",
                         "competenceLacune":"Sécurité"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nom").value("Ndiaye"))
                .andExpect(jsonPath("$.matricule").value("CV-001"))
                .andExpect(jsonPath("$.departement").value("Exploitation"));
        mockMvc.perform(json(post(RH + "/formations/besoins"), """
                        {"employeId":"cv-inconnu","competenceLacune":"Sécurité"}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void evaluation_evalue_et_evaluateur_depuis_les_fiches_validateur_du_jeton() throws Exception {
        mockMvc.perform(json(post(RH + "/evaluations"), """
                        {"employeId":"cv-inconnu","grilleId":"cv-grille","periode":"2026-S2"}"""))
                .andExpect(status().isBadRequest());
        String id = creer(post(RH + "/evaluations"), """
                {"employeId":"cv-awa","grilleId":"cv-grille","periode":"2026-S2","nom":"Faux","poste":"Faux",
                 "evaluateurId":"pirate","evaluateurNom":"Pirate","validateurNom":"Pirate"}""");
        mockMvc.perform(json(put(RH + "/evaluations/{id}/auto-evaluer", id), "{}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Ndiaye"))
                .andExpect(jsonPath("$.poste").value("Agent"))
                .andExpect(jsonPath("$.evaluateurId").doesNotExist())
                .andExpect(jsonPath("$.validateurNom").doesNotExist());
        // Évaluateur inconnu : 400 ; évaluateur choisi : nom recopié depuis sa fiche
        mockMvc.perform(json(put(RH + "/evaluations/{id}/evaluer-manager", id), """
                        {"evaluateurId":"cv-inconnu"}"""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(put(RH + "/evaluations/{id}/evaluer-manager", id), """
                        {"evaluateurId":"cv-chef","evaluateurNom":"Pirate","commentaireManager":"Bien"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluateurId").value("cv-chef"))
                .andExpect(jsonPath("$.evaluateurNom").value("Ibou Fall"));
        // Validation : l'évaluateur reste ; le validateur est le compte connecté ; besoins depuis la fiche
        mockMvc.perform(json(put(RH + "/evaluations/{id}/valider", id), """
                        {"validateurId":"pirate","validateurNom":"Pirate","besoinsFormation":[{"competenceLacune":"Rigueur","nom":"Faux"}]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluateurId").value("cv-chef"))
                .andExpect(jsonPath("$.evaluateurNom").value("Ibou Fall"))
                .andExpect(jsonPath("$.validateurCompteId").value(compteRhId))
                .andExpect(jsonPath("$.validateurNom").value("Moussa Diop"));
        Document besoin = mongoTemplate.getCollection("besoins_formation").find(new Document("employeId", "cv-awa")).first();
        org.assertj.core.api.Assertions.assertThat(besoin).isNotNull();
        org.assertj.core.api.Assertions.assertThat(besoin.getString("nom")).isEqualTo("Ndiaye");
        org.assertj.core.api.Assertions.assertThat(besoin.getString("matricule")).isEqualTo("CV-001");
    }

    @Test
    void evaluateur_absent_prend_la_fiche_du_compte_connecte() throws Exception {
        String id = creer(post(RH + "/evaluations"), """
                {"employeId":"cv-awa","grilleId":"cv-grille","periode":"2026-S1"}""");
        mockMvc.perform(json(put(RH + "/evaluations/{id}/auto-evaluer", id), "{}")).andExpect(status().isOk());
        mockMvc.perform(json(put(RH + "/evaluations/{id}/evaluer-manager", id), "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluateurId").value("cv-moussa"))
                .andExpect(jsonPath("$.evaluateurNom").value("Moussa Diop"));
    }

    @Test
    void formateur_interne_par_fiche_externe_en_texte_libre() throws Exception {
        mockMvc.perform(json(post(RH + "/formations"), """
                        {"titre":"CV Sans fiche","typeFormateur":"INTERNE","formateurNom":"Quelqu'un"}"""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post(RH + "/formations"), """
                        {"titre":"CV Inconnu","typeFormateur":"INTERNE","formateurEmployeId":"cv-inconnu"}"""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post(RH + "/formations"), """
                        {"titre":"CV Externe avec fiche","typeFormateur":"EXTERNE","formateurEmployeId":"cv-chef","formateurNom":"Cabinet"}"""))
                .andExpect(status().isBadRequest());
        String interne = creer(post(RH + "/formations"), """
                {"titre":"CV Interne","typeFormateur":"INTERNE","formateurEmployeId":"cv-chef","formateurNom":"Pirate"}""");
        mockMvc.perform(avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(RH + "/formations/{id}", interne), jetonRh))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formateurEmployeId").value("cv-chef"))
                .andExpect(jsonPath("$.formateurNom").value("Ibou Fall"));
        // Passage en EXTERNE : la fiche est retirée, le nom est libre
        mockMvc.perform(json(put(RH + "/formations/{id}", interne), """
                        {"typeFormateur":"EXTERNE","formateurNom":"Cabinet Conseil"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formateurEmployeId").doesNotExist())
                .andExpect(jsonPath("$.formateurNom").value("Cabinet Conseil"));
    }

    @Test
    void participant_identite_de_la_fiche_et_400_si_fiche_inconnue() throws Exception {
        String formation = creer(post(RH + "/formations"), """
                {"titre":"CV Session","typeFormateur":"EXTERNE","formateurNom":"Cabinet"}""");
        String session = creer(post(RH + "/formations/{id}/sessions", formation), """
                {"lieu":"CV","capaciteMax":5}""");
        mockMvc.perform(json(post(RH + "/formations/sessions/{id}/participants", session), """
                        {"employeId":"cv-inconnu"}"""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post(RH + "/formations/sessions/{id}/participants", session), """
                        {"employeId":"cv-awa","nom":"Faux","matricule":"FAUX"}"""))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.nom").value("Ndiaye"))
                .andExpect(jsonPath("$.matricule").value("CV-001"));
    }

    @Test
    void bulletin_valide_par_le_compte_connecte_jamais_par_la_requete() throws Exception {
        BulletinPaie b = mongoTemplate.save(BulletinPaie.builder().employeId("cv-awa").matricule("CV-001")
                .nom("Ndiaye").prenom("Awa").statut(StatutBulletin.BROUILLON).build());
        mockMvc.perform(json(put("/api/paie/bulletins/{id}/valider", b.getId()), """
                        {"validateurId":"pirate","validateurNom":"Pirate","commentaire":"RAS"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("VALIDE"))
                .andExpect(jsonPath("$.validateurId").value(compteRhId))
                .andExpect(jsonPath("$.validateurNom").value("Moussa Diop"))
                .andExpect(jsonPath("$.commentaire").value("RAS"));
        // La modification d'un bulletin ne réécrit pas l'identité
        BulletinPaie brouillon = mongoTemplate.save(BulletinPaie.builder().employeId("cv-awa").matricule("CV-001")
                .nom("Ndiaye").prenom("Awa").poste("Agent").statut(StatutBulletin.BROUILLON).build());
        mockMvc.perform(json(put("/api/paie/bulletins/{id}", brouillon.getId()), """
                        {"nom":"Faux","prenom":"Nom","poste":"Faux"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Ndiaye"))
                .andExpect(jsonPath("$.poste").value("Agent"));
    }
}
