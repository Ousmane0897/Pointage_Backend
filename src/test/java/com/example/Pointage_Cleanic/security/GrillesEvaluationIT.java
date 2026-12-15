package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.migrations.GrillesEvaluationVersionMigration;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Grilles d'évaluation RH (correctifs e2e 1d-2), chaîne de sécurité réelle : les routes que l'écran
 * appelait sans que le serveur les serve. Droits sur {@code rh.evaluations} : LECTURE lit, SAISIE crée
 * et modifie, VALIDATION désactive et réactive ; pas de DELETE. Règles de la grille, verrou optimiste,
 * désactivation motivée, refus d'une grille désactivée pour une nouvelle évaluation, migration 0048.
 */
class GrillesEvaluationIT extends SecuriteITBase {

    private static final String BASE = "/api/developpement-rh/evaluations/grilles";
    private static final String COLLECTION = GrillesEvaluationVersionMigration.COLLECTION;

    @Autowired
    private GrillesEvaluationVersionMigration migration;

    private String lecteur;
    private String saisie;
    private String validateur;

    @BeforeEach
    void preparer() {
        mongoTemplate.getCollection(COLLECTION).deleteMany(new Document());
        lecteur = jetonCompte("lecteur.grilles@exemple.test", Map.of("rh.evaluations", NiveauDroit.LECTURE), Set.of());
        saisie = jetonCompte("saisie.grilles@exemple.test", Map.of("rh.evaluations", NiveauDroit.SAISIE), Set.of());
        validateur = jetonCompte("validateur.grilles@exemple.test", Map.of("rh.evaluations", NiveauDroit.VALIDATION), Set.of());
    }

    private static String grille(String titre, int poids1, int poids2) {
        return """
                {"titre":"%s","description":"Grille d'essai","postesConcernes":["Agent"],"departementsConcernes":["Exploitation"],
                 "criteres":[{"code":"QUAL","libelle":"Qualité","poids":%d,"categorie":"TECHNIQUE"},
                             {"code":"PONC","libelle":"Ponctualité","poids":%d,"categorie":"COMPORTEMENTAL"}]}
                """.formatted(titre, poids1, poids2);
    }

    private JsonNode creer(String titre) throws Exception {
        String corps = mockMvc.perform(avec(post(BASE), saisie).contentType(MediaType.APPLICATION_JSON).content(grille(titre, 60, 40)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(corps);
    }

    private org.springframework.test.web.servlet.ResultActions desactiver(String id, String jeton, String motif) throws Exception {
        return mockMvc.perform(avec(post(BASE + "/" + id + "/desactiver"), jeton)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"" + motif + "\"}"));
    }

    @Test
    void droits_lecture_saisie_validation() throws Exception {
        String rhAutre = jetonCompte("paie.grilles@exemple.test", Map.of("rh.grilleSalariale", NiveauDroit.TOUT), Set.of());

        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(avec(get(BASE), jetonSansDroit())).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), rhAutre)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), lecteur)).andExpect(status().isOk());

        // Création : LECTURE refusée, SAISIE acceptée
        mockMvc.perform(avec(post(BASE), lecteur).contentType(MediaType.APPLICATION_JSON).content(grille("Refusée", 60, 40)))
                .andExpect(status().isForbidden());
        String id = creer("Annuelle").get("id").asText();

        // Désactivation et réactivation : VALIDATION seulement
        desactiver(id, saisie, "Remplacée par la grille 2027").andExpect(status().isForbidden());
        desactiver(id, validateur, "Remplacée par la grille 2027").andExpect(status().isOk());
        mockMvc.perform(avec(post(BASE + "/" + id + "/reactiver"), saisie)).andExpect(status().isForbidden());
        mockMvc.perform(avec(post(BASE + "/" + id + "/reactiver"), validateur)).andExpect(status().isOk());
    }

    @Test
    void creation_liste_paginee_avec_recherche_et_lecture() throws Exception {
        JsonNode creee = creer("Évaluation annuelle des agents");
        creer("Entretien de fin de période d'essai");
        assertThat(creee.get("actif").asBoolean()).isTrue();
        assertThat(creee.get("version").asLong()).isZero();
        assertThat(creee.get("dateCreation").asText()).isNotBlank();

        mockMvc.perform(avec(get(BASE).param("q", "annuelle"), lecteur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titre").value("Évaluation annuelle des agents"));
        mockMvc.perform(avec(get(BASE).param("size", "1").param("page", "1"), lecteur))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(avec(get(BASE + "/" + creee.get("id").asText()), lecteur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.criteres.length()").value(2));
        mockMvc.perform(avec(get(BASE + "/inconnue"), lecteur)).andExpect(status().isNotFound());
    }

    @Test
    void regles_de_la_grille() throws Exception {
        mockMvc.perform(avec(post(BASE), saisie).contentType(MediaType.APPLICATION_JSON).content(grille("Somme fausse", 60, 30)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("100")));
        mockMvc.perform(avec(post(BASE), saisie).contentType(MediaType.APPLICATION_JSON).content(grille(" ", 60, 40)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(avec(post(BASE), saisie).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"titre\":\"Sans critère\",\"criteres\":[]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(avec(post(BASE), saisie).contentType(MediaType.APPLICATION_JSON).content("""
                        {"titre":"Doublon","criteres":[{"code":"A","libelle":"Un","poids":50},{"code":"A","libelle":"Deux","poids":50}]}
                        """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void modification_sous_verrou_optimiste() throws Exception {
        JsonNode creee = creer("Version un");
        String id = creee.get("id").asText();
        String corps = grille("Version deux", 50, 50).replaceFirst("\\{", "{\"version\":0,");
        mockMvc.perform(avec(put(BASE + "/" + id), saisie).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Version deux"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.actif").value(true));
        // Même version 0 envoyée une seconde fois : la grille a changé entre-temps
        mockMvc.perform(avec(put(BASE + "/" + id), saisie).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLIT_VERSION"));
    }

    @Test
    void desactivation_motivee_puis_reactivation() throws Exception {
        String id = creer("À retirer").get("id").asText();
        desactiver(id, validateur, "court").andExpect(status().isBadRequest());
        desactiver(id, validateur, "Grille remplacée en 2027")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actif").value(false))
                .andExpect(jsonPath("$.motifDesactivation").value("Grille remplacée en 2027"))
                .andExpect(jsonPath("$.desactiveLe").exists());
        desactiver(id, validateur, "Grille remplacée en 2027").andExpect(status().isConflict());
        mockMvc.perform(avec(get(BASE).param("actif", "false"), lecteur)).andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(avec(post(BASE + "/" + id + "/reactiver"), validateur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actif").value(true))
                .andExpect(jsonPath("$.motifDesactivation").doesNotExist());
        mockMvc.perform(avec(post(BASE + "/" + id + "/reactiver"), validateur)).andExpect(status().isConflict());
    }

    @Test
    void une_grille_desactivee_n_ouvre_pas_de_nouvelle_evaluation() throws Exception {
        String id = creer("Désactivée").get("id").asText();
        desactiver(id, validateur, "Grille remplacée en 2027").andExpect(status().isOk());
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", "grilles-it-fiche"));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", "grilles-it-fiche")
                .append("matricule", "GRI-001").append("nom", "Sow").append("prenom", "Awa")
                .append("departement", "Exploitation").append("statut", "ACTIF").append("version", 0L));
        String evaluateur = jetonCompte("evaluateur.grilles@exemple.test",
                Map.of("rh.evaluations", NiveauDroit.SAISIE, "rh.dossierEmploye", NiveauDroit.LECTURE), Set.of());
        mockMvc.perform(avec(post("/api/developpement-rh/evaluations"), evaluateur).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeId\":\"grilles-it-fiche\",\"grilleId\":\"" + id + "\",\"periode\":\"2026-GRI\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("désactivée")));
    }

    @Test
    void migration_0048_pose_la_version_et_rend_la_grille_modifiable() throws Exception {
        mongoTemplate.getCollection(COLLECTION).insertOne(new Document("_id", "grille-ancienne")
                .append("titre", "Ancienne").append("actif", true)
                .append("criteres", List.of(new Document("code", "A").append("libelle", "Un").append("poids", 100))));
        migration.executer();
        migration.executer(); // rejouable
        assertThat(mongoTemplate.getCollection(COLLECTION).find(new Document("_id", "grille-ancienne")).first().get("version"))
                .isEqualTo(0L);
        desactiver("grille-ancienne", validateur, "Ancienne grille retirée").andExpect(status().isOk());
        assertThat(mongoTemplate.getCollection(COLLECTION).countDocuments(new Document("_id", "grille-ancienne"))).isEqualTo(1);
    }
}
