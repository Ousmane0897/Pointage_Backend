package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1d-2, catégorie C (contrôles Terrain) : {@code saisiParCompteId} vient du jeton ; le contrôleur est une
 * fiche du Personnel validée (400 si inconnue), sinon la fiche du compte connecté, sinon vide ; son nom est
 * recopié depuis la fiche, jamais pris de la requête. Le filtre de liste {@code controleurEmployeId} reste.
 */
class ControleTerrainControleurIT extends SecuriteITBase {

    private static final String DOSSIERS = "dossiers_employes";
    private static final String BASE = "/api/terrain/controles-terrain";

    private String compteRelieId;
    private String compteSansFicheId;
    private String jetonRelie;
    private String jetonSansFiche;

    @BeforeEach
    void preparer() {
        nettoyer();
        mongoTemplate.getCollection(DOSSIERS).insertMany(List.of(
                fiche("tc-awa", "TC-001", "Ndiaye", "Awa"),
                fiche("tc-moi", "TC-002", "Sarr", "Fatou")));
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("_id", "tc-site").append("code", "TC-S")
                .append("nom", "Site contrôle").append("actif", true).append("version", 0L));
        Map<String, NiveauDroit> droits = Map.of("terrain.controleQualite", NiveauDroit.TOUT);
        Compte relie = compte("tc.relie@exemple.test", profilDeTest(droits, Set.of()));
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(relie.getId())),
                Update.update("employeId", "tc-moi"), Compte.class);
        compteRelieId = relie.getId();
        jetonRelie = jeton(mongoTemplate.findById(compteRelieId, Compte.class));
        Compte sansFiche = compte("tc.sansfiche@exemple.test", profilDeTest(droits, Set.of()));
        compteSansFicheId = sansFiche.getId();
        jetonSansFiche = jeton(sansFiche);
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("_id", new Document("$regex", "^tc-")));
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("_id", "tc-site"));
        mongoTemplate.getCollection("terrain_controles").deleteMany(new Document("siteId", "tc-site"));
        supprimerCompte("tc.relie@exemple.test");
        supprimerCompte("tc.sansfiche@exemple.test");
    }

    private static Document fiche(String id, String matricule, String nom, String prenom) {
        return new Document("_id", id).append("matricule", matricule).append("nom", nom).append("prenom", prenom)
                .append("departement", "Exploitation").append("statut", "ACTIF").append("version", 0L);
    }

    private ResultActions creer(String jeton, String champsControleur) throws Exception {
        String json = "{\"siteId\":\"tc-site\",\"notations\":[{\"note\":9,\"poids\":1}]" + champsControleur + "}";
        return mockMvc.perform(avec(multipart(BASE).file(new MockMultipartFile("controle", "",
                MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8))), jeton));
    }

    @Test
    void controleur_inconnu_400() throws Exception {
        creer(jetonRelie, ",\"controleurEmployeId\":\"tc-inconnu\"").andExpect(status().isBadRequest());
    }

    @Test
    void controleur_choisi_nom_recopie_et_saisi_par_pris_du_jeton() throws Exception {
        creer(jetonRelie, ",\"controleurEmployeId\":\"tc-awa\",\"controleurNom\":\"Nom inventé\","
                + "\"saisiParCompteId\":\"compte-invente\"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.controleurEmployeId").value("tc-awa"))
                .andExpect(jsonPath("$.controleurNom").value("Awa Ndiaye"))
                .andExpect(jsonPath("$.saisiParCompteId").value(compteRelieId));
    }

    @Test
    void controleur_absent_fiche_du_compte_connecte_sinon_vide() throws Exception {
        creer(jetonRelie, "").andExpect(status().isCreated())
                .andExpect(jsonPath("$.controleurEmployeId").value("tc-moi"))
                .andExpect(jsonPath("$.controleurNom").value("Fatou Sarr"))
                .andExpect(jsonPath("$.saisiParCompteId").value(compteRelieId));

        creer(jetonSansFiche, ",\"controleurNom\":\"Nom inventé\"").andExpect(status().isCreated())
                .andExpect(jsonPath("$.controleurEmployeId").value(nullValue()))
                .andExpect(jsonPath("$.controleurNom").value(nullValue()))
                .andExpect(jsonPath("$.saisiParCompteId").value(compteSansFicheId));
    }

    @Test
    void filtre_de_liste_par_controleur_inchange() throws Exception {
        creer(jetonRelie, ",\"controleurEmployeId\":\"tc-awa\"").andExpect(status().isCreated());
        creer(jetonRelie, "").andExpect(status().isCreated());

        mockMvc.perform(avec(get(BASE).param("siteId", "tc-site").param("controleurEmployeId", "tc-awa"), jetonRelie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].controleurNom").value("Awa Ndiaye"));
    }
}
