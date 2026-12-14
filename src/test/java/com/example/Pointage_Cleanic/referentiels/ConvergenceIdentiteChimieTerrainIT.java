package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.productionchimie.FicheFormulation;
import com.example.Pointage_Cleanic.entities.productionchimie.Lot;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1d-2, catégorie B (Production Chimie et Terrain) : opérateur d'un OF, contrôleur d'un contrôle
 * qualité et technicien du matériel sont des fiches du Personnel validées (400 si inconnues) ; les
 * noms sont recopiés depuis la fiche, jamais pris de la requête. Sécurité active (vrais jetons).
 */
class ConvergenceIdentiteChimieTerrainIT extends SecuriteITBase {

    private static final String DOSSIERS = "dossiers_employes";

    private String jeton;
    private String jetonSansFiche;

    @BeforeEach
    void preparer() {
        nettoyer();
        mongoTemplate.getCollection(DOSSIERS).insertMany(List.of(
                fiche("ct-awa", "CT-001", "Ndiaye", "Awa", "Production"),
                fiche("ct-ibou", "CT-002", "Fall", "Ibou", "Maintenance"),
                fiche("ct-moi", "CT-003", "Sarr", "Fatou", "Qualité")));
        Map<String, NiveauDroit> droits = Map.of(
                "productionChimie.ordresFabrication", NiveauDroit.TOUT,
                "productionChimie.controleQualite", NiveauDroit.TOUT,
                "terrain.materiel", NiveauDroit.TOUT);
        Compte relie = compte("chimie.convergence@exemple.test", profilDeTest(droits, Set.of()));
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(relie.getId())),
                Update.update("employeId", "ct-moi"), Compte.class);
        jeton = jeton(mongoTemplate.findById(relie.getId(), Compte.class));
        jetonSansFiche = jeton(compte("chimie.sansfiche@exemple.test", profilDeTest(droits, Set.of())));

        mongoTemplate.save(FicheFormulation.builder().id("ct-form").code("CT-F").nom("Formule CT").versionCourante(1).build());
        mongoTemplate.save(Lot.builder().id("ct-lot").numero("LOT-CT-1").produitNom("Produit CT").build());
        mongoTemplate.save(Materiel.builder().id("ct-mat").code("CT-M").nom("Autolaveuse CT").build());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("_id", new Document("$regex", "^ct-")));
        mongoTemplate.getCollection("production_chimie_formulations").deleteMany(new Document("_id", "ct-form"));
        mongoTemplate.getCollection("production_chimie_lots").deleteMany(new Document("_id", "ct-lot"));
        mongoTemplate.getCollection("production_chimie_ordres_fabrication").deleteMany(new Document("formulationId", "ct-form"));
        mongoTemplate.getCollection("production_chimie_controles_qualite").deleteMany(new Document("lotId", "ct-lot"));
        mongoTemplate.getCollection("terrain_materiel").deleteMany(new Document("_id", "ct-mat"));
        mongoTemplate.getCollection("terrain_evenements_materiel").deleteMany(new Document("materielId", "ct-mat"));
        mongoTemplate.getCollection("terrain_maintenances_programmees").deleteMany(new Document("materielId", "ct-mat"));
    }

    private static Document fiche(String id, String matricule, String nom, String prenom, String departement) {
        return new Document("_id", id).append("matricule", matricule).append("nom", nom).append("prenom", prenom)
                .append("departement", departement).append("statut", "ACTIF").append("version", 0L);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String corps) {
        return avec(req, jeton).contentType(MediaType.APPLICATION_JSON).content(corps);
    }

    private static String of(String operateurId) {
        return """
                {"produitNom":"Produit CT","formulationId":"ct-form","quantiteCible":100,"uniteCible":"KG",
                 "dateLancementPrevue":"2026-12-20T08:00:00","operateurResponsableId":"%s",
                 "operateurResponsableNom":"Pirate"}""".formatted(operateurId);
    }

    @Test
    void ordre_de_fabrication_operateur_recopie_de_la_fiche_et_400_si_inconnu() throws Exception {
        String reponse = mockMvc.perform(json(post("/api/production-chimie/ordres"), of("ct-awa")))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.operateurResponsableId").value("ct-awa"))
                .andExpect(jsonPath("$.operateurResponsableNom").value("Awa Ndiaye"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(reponse, "$.id");

        mockMvc.perform(json(put("/api/production-chimie/ordres/{id}", id), of("ct-ibou")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operateurResponsableNom").value("Ibou Fall"));

        mockMvc.perform(json(post("/api/production-chimie/ordres"), of("ct-inconnu")))
                .andExpect(status().isBadRequest());
    }

    private MockHttpServletRequestBuilder controle(String jetonUtilise, String controleurId) {
        String champ = controleurId == null ? "" : "\"controleurId\":\"" + controleurId + "\",";
        String corps = """
                {"lotId":"ct-lot","dateControle":"2026-12-10T10:00:00",%s"controleurNom":"Pirate","decision":"VALIDE"}"""
                .formatted(champ);
        MockMultipartFile partie = new MockMultipartFile("controle", "", MediaType.APPLICATION_JSON_VALUE, corps.getBytes());
        return avec(multipart("/api/production-chimie/controle-qualite/controles").file(partie), jetonUtilise);
    }

    @Test
    void controle_qualite_controleur_choisi_sinon_fiche_du_compte_sinon_vide() throws Exception {
        mockMvc.perform(controle(jeton, "ct-awa"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.controleurId").value("ct-awa"))
                .andExpect(jsonPath("$.controleurNom").value("Awa Ndiaye"));
        mockMvc.perform(controle(jeton, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.controleurId").value("ct-moi"))
                .andExpect(jsonPath("$.controleurNom").value("Fatou Sarr"));
        mockMvc.perform(controle(jetonSansFiche, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.controleurId").doesNotExist())
                .andExpect(jsonPath("$.controleurNom").doesNotExist());
        mockMvc.perform(controle(jeton, "ct-inconnu"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void materiel_technicien_de_tout_departement_nom_recopie_et_400_si_inconnu() throws Exception {
        mockMvc.perform(json(post("/api/terrain/materiel/{id}/maintenance", "ct-mat"), """
                        {"technicienEmployeId":"ct-ibou","technicienNom":"Pirate","description":"Révision"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technicienEmployeId").value("ct-ibou"))
                .andExpect(jsonPath("$.technicienNom").value("Ibou Fall"));
        mockMvc.perform(json(post("/api/terrain/materiel/{id}/maintenance", "ct-mat"), """
                        {"description":"Sans technicien","technicienNom":"Pirate"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technicienNom").doesNotExist());
        mockMvc.perform(json(post("/api/terrain/materiel/{id}/maintenance", "ct-mat"), """
                        {"technicienEmployeId":"ct-inconnu"}"""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(json(post("/api/terrain/materiel/maintenance-programmee"), """
                        {"materielId":"ct-mat","dateProgrammee":"2026-12-30","technicienEmployeId":"ct-awa",
                         "technicienNom":"Pirate"}"""))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.materielNom").value("Autolaveuse CT"))
                .andExpect(jsonPath("$.technicienNom").value("Awa Ndiaye"));
        mockMvc.perform(json(post("/api/terrain/materiel/maintenance-programmee"), """
                        {"materielId":"ct-mat","dateProgrammee":"2026-12-30","technicienEmployeId":"ct-inconnu"}"""))
                .andExpect(status().isBadRequest());
    }
}
