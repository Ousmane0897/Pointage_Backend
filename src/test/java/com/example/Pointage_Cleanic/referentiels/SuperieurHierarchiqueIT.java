package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1d-2, catégorie C : la fiche ne garde que {@code superieurHierarchiqueId} ; le nom du supérieur est
 * résolu à la lecture (en lot pour les listes). Un id inconnu ou désignant la fiche elle-même est
 * refusé (400). Une demande de congé garde l'instantané figé à son dépôt.
 */
class SuperieurHierarchiqueIT extends SecuriteITBase {

    private static final String DOSSIERS = "dossiers_employes";
    private static final String EMAIL = "sh.agent@exemple.test";

    private String jeton;

    @BeforeEach
    void preparer() {
        nettoyer();
        mongoTemplate.getCollection(DOSSIERS).insertMany(List.of(
                fiche("sh-chef", "SH-CHEF", "Ndiaye", "Awa", null),
                fiche("sh-agent", "SH-AGENT", "Fall", "Moussa", "sh-chef").append("email", EMAIL)));
        Compte c = compte(EMAIL, profilDeTest(Map.of(
                "rh.dossierEmploye", NiveauDroit.TOUT,
                "rh.organigramme", NiveauDroit.LECTURE), Set.of()));
        jeton = jeton(c);
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("matricule", new Document("$regex", "^SH-")));
        mongoTemplate.getCollection("conges").deleteMany(new Document("employeId", "sh-agent"));
        supprimerCompte(EMAIL);
    }

    private static Document fiche(String id, String matricule, String nom, String prenom, String superieurId) {
        Document d = new Document("_id", id).append("matricule", matricule).append("nom", nom)
                .append("prenom", prenom).append("statut", "ACTIF").append("version", 0L);
        if (superieurId != null) {
            d.append("superieurHierarchiqueId", superieurId);
        }
        return d;
    }

    private void renommerChef(String nom) {
        mongoTemplate.getCollection(DOSSIERS).updateOne(new Document("_id", "sh-chef"),
                new Document("$set", new Document("nom", nom)));
    }

    private static MockMultipartFile dossier(String json) {
        return new MockMultipartFile("dossier", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void superieur_inconnu_ou_soi_meme_400() throws Exception {
        mockMvc.perform(avec(multipart("/api/gestion-personnel/employes").file(dossier(
                        "{\"matricule\":\"SH-NEUF\",\"agentId\":\"8851\",\"nom\":\"Neuf\",\"prenom\":\"Agent\","
                                + "\"statut\":\"ACTIF\",\"superieurHierarchiqueId\":\"sh-inexistant\"}")), jeton))
                .andExpect(status().isBadRequest());
        assertThat(mongoTemplate.getCollection(DOSSIERS).countDocuments(new Document("matricule", "SH-NEUF"))).isZero();

        mockMvc.perform(avec(multipart("/api/gestion-personnel/employes/{id}", "sh-agent")
                        .file(dossier("{\"superieurHierarchiqueId\":\"sh-agent\"}"))
                        .with(r -> { r.setMethod("PUT"); return r; }), jeton))
                .andExpect(status().isBadRequest());

        // Un supérieur existant est accepté ; le nom envoyé est ignoré et n'est jamais stocké.
        mockMvc.perform(avec(multipart("/api/gestion-personnel/employes").file(dossier(
                        "{\"matricule\":\"SH-NEUF\",\"agentId\":\"8851\",\"nom\":\"Neuf\",\"prenom\":\"Agent\","
                                + "\"statut\":\"ACTIF\",\"superieurHierarchiqueId\":\"sh-chef\","
                                + "\"superieurHierarchiqueNom\":\"Nom inventé\"}")), jeton))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.superieurHierarchiqueNom").value("Awa Ndiaye"));
        Document cree = mongoTemplate.getCollection(DOSSIERS).find(new Document("matricule", "SH-NEUF")).first();
        assertThat(cree).isNotNull();
        assertThat(cree.containsKey("superieurHierarchiqueNom")).as("nom du supérieur jamais stocké").isFalse();
    }

    @Test
    void le_renommage_du_superieur_se_voit_a_la_lecture_mais_pas_sur_la_demande_de_conge() throws Exception {
        mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", "sh-agent"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.superieurHierarchiqueNom").value("Awa Ndiaye"));

        String reponse = mockMvc.perform(avec(post("/api/temps-presences/conges/demandes"), jeton)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ANNUEL\",\"dateDebut\":\"2026-08-10\",\"dateFin\":\"2026-08-14\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.superieurHierarchiqueNom").value("Awa Ndiaye"))
                .andReturn().getResponse().getContentAsString();
        String demandeId = com.jayway.jsonpath.JsonPath.read(reponse, "$.id");

        renommerChef("Ndiaye-Sarr");

        mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", "sh-agent"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.superieurHierarchiqueNom").value("Awa Ndiaye-Sarr"));
        mockMvc.perform(avec(get("/api/temps-presences/conges/moi"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.superieurHierarchiqueNom").value("Awa Ndiaye-Sarr"));
        mockMvc.perform(avec(get("/api/gestion-personnel/organigramme/departements"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='sh-agent')].managerOps").value("Awa Ndiaye-Sarr"));
        // L'instantané figé au dépôt de la demande ne change pas.
        mockMvc.perform(avec(get("/api/temps-presences/conges/demandes/{id}", demandeId), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.superieurHierarchiqueNom").value("Awa Ndiaye"));
    }

    private long lecturesDeLaListe() throws Exception {
        try (CompteurRequetesMongo compteur = CompteurRequetesMongo.demarrer(mongoTemplate, DOSSIERS)) {
            mockMvc.perform(avec(get("/api/gestion-personnel/employes").param("q", "SH-L").param("size", "100"), jeton))
                    .andExpect(status().isOk());
            return compteur.lectures();
        }
    }

    @Test
    void la_liste_de_60_fiches_resout_les_superieurs_en_une_seule_requete() throws Exception {
        mongoTemplate.getCollection(DOSSIERS).insertMany(List.of(
                fiche("sh-c0", "SH-C0", "Chef", "Zéro", null),
                fiche("sh-l0", "SH-L0", "Liste", "Zéro", "sh-c0")));
        long uneFiche = lecturesDeLaListe();
        // Garde : une mesure de base nulle rendrait la comparaison sans objet (0 = 0).
        assertThat(uneFiche).as("lectures de la liste comptées pour une seule fiche").isPositive();

        List<Document> fiches = new ArrayList<>();
        for (int i = 1; i < 60; i++) {
            fiches.add(fiche("sh-c" + i, "SH-C" + i, "Chef" + i, "Prénom", null));
            fiches.add(fiche("sh-l" + i, "SH-L" + i, "Liste" + i, "Prénom", "sh-c" + i));
        }
        mongoTemplate.getCollection(DOSSIERS).insertMany(fiches);

        mockMvc.perform(avec(get("/api/gestion-personnel/employes").param("q", "SH-L").param("size", "100"), jeton))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(60))
                .andExpect(jsonPath("$.content[?(@.matricule=='SH-L59')].superieurHierarchiqueNom").value("Prénom Chef59"));
        assertThat(lecturesDeLaListe()).as("60 supérieurs résolus en une seule requête, comme pour un seul")
                .isEqualTo(uneFiche);
    }
}
