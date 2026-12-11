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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code ReferentielEmployeIT} du plan (lot 1 / 1d, critère 2) : un employé créé dans RH est lisible
 * par Stock, Terrain et Chimie sous {@code /api/referentiels/employes}, filtré par le périmètre ; ses
 * coordonnées suivent la règle fixe {@code COORDONNEES} (décision du 09/12, quatre cas) : visibles
 * par la RH ({@code rh.dossierEmploye} en LECTURE), par la personne, par son supérieur hiérarchique,
 * par un compte {@code terrain.*} dont le périmètre couvre un site de l'employé (vide = tous) ;
 * masquées pour les autres (Stock, Chimie). Hors périmètre : absent de la liste, 404 sur la fiche.
 */
class ReferentielEmployeIT extends SecuriteITBase {

    private static final String BASE = "/api/referentiels/employes";
    private static final String DOSSIERS = "dossiers_employes";

    private String rh;

    @BeforeEach
    void preparer() throws Exception {
        nettoyer();
        mongoTemplate.getCollection("sites_clients").insertMany(List.of(
                new Document("_id", "re-s1").append("code", "RE1").append("nom", "Site RE 1").append("actif", true),
                new Document("_id", "re-s2").append("code", "RE2").append("nom", "Site RE 2").append("actif", true)));
        mongoTemplate.getCollection(DOSSIERS).insertOne(new Document("_id", "re-chef").append("matricule", "RE-CHEF")
                .append("nom", "Chef").append("prenom", "Equipe").append("departement", "Exploitation").append("statut", "ACTIF")
                .append("version", 0L));
        rh = jetonCompte("rh.referentiel@exemple.test", Map.of("rh.dossierEmploye", NiveauDroit.TOUT), Set.of());
        // Création par RH : la fiche du Personnel est la seule source de l'identité
        String dossier = """
                {"matricule":"RE-001","agentId":"8801","nom":"Ndiaye","prenom":"Awa","poste":"Agent","departement":"Exploitation",
                 "statut":"ACTIF","telephone":"77 555 00 01","email":"awa.re@exemple.test",
                 "superieurHierarchiqueId":"re-chef",
                 "affectations":[{"siteId":"re-s1","dateEntree":"2026-01-01"}]}""";
        mockMvc.perform(avec(multipart("/api/gestion-personnel/employes")
                        .file(new MockMultipartFile("dossier", "", MediaType.APPLICATION_JSON_VALUE, dossier.getBytes())), rh))
                .andExpect(status().isCreated());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("matricule", new Document("$regex", "^RE-")));
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("agentId", "8801"));
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("_id", new Document("$regex", "^re-")));
    }

    private String idAwa() {
        return mongoTemplate.findOne(Query.query(Criteria.where("matricule").is("RE-001")), Document.class, DOSSIERS).get("_id").toString();
    }

    private String jetonAvecPerimetre(String email, Map<String, NiveauDroit> droits, List<String> sites, String employeId) {
        Compte c = compte(email, profilDeTest(droits, Set.of()));
        Update u = Update.update("perimetre.siteIds", sites);
        if (employeId != null) {
            u.set("employeId", employeId);
        }
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(c.getId())), u, Compte.class);
        serviceDroits.invaliderTout();
        return jeton(mongoTemplate.findById(c.getId(), Compte.class));
    }

    @Test
    void lisible_par_stock_terrain_et_chimie_avec_l_identite_de_la_fiche() throws Exception {
        String id = idAwa();
        for (Map<String, NiveauDroit> droits : List.of(Map.of("stock.bonsSortie", NiveauDroit.LECTURE),
                Map.of("terrain.planning", NiveauDroit.LECTURE), Map.of("productionChimie.ordres", NiveauDroit.LECTURE))) {
            String jeton = jetonCompte("lecteur." + droits.keySet().iterator().next() + "@exemple.test", droits, Set.of());
            mockMvc.perform(avec(get(BASE).param("q", "ndiaye"), jeton)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[?(@.id=='" + id + "')].matricule").value("RE-001"))
                    .andExpect(jsonPath("$.content[?(@.id=='" + id + "')].sites[0].siteId").value("re-s1"))
                    .andExpect(jsonPath("$.content[?(@.id=='" + id + "')].superieurId").value("re-chef"));
            mockMvc.perform(avec(get(BASE + "/{id}", id), jeton)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.nom").value("Ndiaye"))
                    .andExpect(jsonPath("$.dateNaissance").doesNotExist())
                    .andExpect(jsonPath("$.rib").doesNotExist())
                    .andExpect(jsonPath("$.agentId").doesNotExist());
        }
        // Filtres : site, département
        mockMvc.perform(avec(get(BASE).param("siteId", "re-s2"), rh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(id))));
        mockMvc.perform(avec(get(BASE).param("siteId", "re-s1").param("departement", "exploitation"), rh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(id)));
        // Sans droit : 403 ; sans jeton : 401
        mockMvc.perform(avec(get(BASE), jetonSansDroit())).andExpect(status().isForbidden());
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
    }

    /**
     * Vérification du 11/12 : une page du référentiel plafonne à 200 fiches. Au-delà, un employé reste
     * accessible par la recherche côté serveur (`q`), que les écrans appellent à la frappe : la 250e
     * fiche, absente de la première page, est retrouvée par son matricule et par son nom.
     */
    @Test
    void au_dela_de_200_fiches_la_250e_est_retrouvee_par_la_recherche() throws Exception {
        List<Document> fiches = new ArrayList<>();
        for (int i = 1; i <= 260; i++) {
            String n = String.format("%03d", i);
            fiches.add(new Document("_id", "re-vol-" + n).append("matricule", "RE-V" + n).append("nom", "Volume")
                    .append("prenom", "Agent" + n).append("departement", "Production").append("statut", "ACTIF")
                    .append("version", 0L));
        }
        mongoTemplate.getCollection(DOSSIERS).insertMany(fiches);
        String chimie = jetonCompte("chimie.volume@exemple.test", Map.of("productionChimie.ordres", NiveauDroit.SAISIE), Set.of());

        // Une page demandée plus grande que le plafond : 200 fiches, la 250e n'y est pas.
        mockMvc.perform(avec(get(BASE).param("statut", "ACTIF").param("size", "1000"), chimie)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(200)))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(260)))
                .andExpect(jsonPath("$.content[*].id", not(hasItem("re-vol-250"))));
        // La recherche du serveur la retrouve, par matricule comme par nom.
        mockMvc.perform(avec(get(BASE).param("q", "RE-V250").param("statut", "ACTIF").param("size", "20"), chimie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value("re-vol-250"));
        mockMvc.perform(avec(get(BASE).param("q", "agent250").param("size", "20"), chimie)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem("re-vol-250")));
    }

    @Test
    void coordonnees_visibles_dans_les_quatre_cas_seulement() throws Exception {
        String id = idAwa();
        // 1. RH (rh.dossierEmploye en LECTURE)
        String rhLecture = jetonCompte("rh.lecture.referentiel@exemple.test", Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of());
        visibles(rhLecture, id);
        // 2. La personne elle-même (compte Stock relié à sa fiche)
        visibles(jetonAvecPerimetre("awa.compte@exemple.test", Map.of("stock.bonsSortie", NiveauDroit.LECTURE), List.of(), id), id);
        // 3. Son supérieur hiérarchique
        visibles(jetonAvecPerimetre("chef.compte@exemple.test", Map.of("stock.bonsSortie", NiveauDroit.LECTURE), List.of(), "re-chef"), id);
        // 4. Un compte terrain.* dont le périmètre couvre un site de l'employé, ou vide (= tous)
        visibles(jetonAvecPerimetre("superviseur.s1@exemple.test", Map.of("terrain.planning", NiveauDroit.LECTURE), List.of("re-s1"), null), id);
        visibles(jetonAvecPerimetre("superviseur.tous@exemple.test", Map.of("terrain.planning", NiveauDroit.LECTURE), List.of(), null), id);

        // Masquées : Stock, Chimie, Stock avec un périmètre qui couvre le site (pas terrain.*)
        masquees(jetonCompte("stock.referentiel@exemple.test", Map.of("stock.bonsSortie", NiveauDroit.TOUT), Set.of()), id);
        masquees(jetonCompte("chimie.referentiel@exemple.test", Map.of("productionChimie.ordres", NiveauDroit.TOUT), Set.of()), id);
        masquees(jetonAvecPerimetre("stock.s1@exemple.test", Map.of("stock.bonsSortie", NiveauDroit.LECTURE), List.of("re-s1"), null), id);
        // RH sur un autre sous-module (congés) sans rh.dossierEmploye : masquées
        masquees(jetonCompte("conges.referentiel@exemple.test", Map.of("rh.conges", NiveauDroit.VALIDATION), Set.of()), id);

        // Hors périmètre : absent de la liste et 404 (l'existence n'est pas révélée)
        String horsPerimetre = jetonAvecPerimetre("superviseur.s2@exemple.test", Map.of("terrain.planning", NiveauDroit.LECTURE), List.of("re-s2"), null);
        mockMvc.perform(avec(get(BASE), horsPerimetre)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(id))));
        mockMvc.perform(avec(get(BASE + "/{id}", id), horsPerimetre)).andExpect(status().isNotFound());
    }

    @Test
    void la_route_rh_ne_sert_aux_autres_modules_que_la_projection() throws Exception {
        String id = idAwa();
        String stock = jetonCompte("stock.vue.referentiel@exemple.test", Map.of("stock.bonsSortie", NiveauDroit.LECTURE), Set.of());
        mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", id), stock)).andExpect(status().isOk())
                .andExpect(jsonPath("$.matricule").value("RE-001"))
                .andExpect(jsonPath("$.telephone").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$._masques", hasItem("telephone")))
                .andExpect(jsonPath("$.affectations").doesNotExist())
                .andExpect(jsonPath("$.agentId").doesNotExist());
        mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", id), rh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.telephone").value("+221775550001"))
                .andExpect(jsonPath("$.affectations[0].siteId").value("re-s1"));
    }

    private void visibles(String jeton, String id) throws Exception {
        mockMvc.perform(avec(get(BASE + "/{id}", id), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.telephone").value("+221775550001"))
                .andExpect(jsonPath("$.email").value("awa.re@exemple.test"))
                .andExpect(jsonPath("$._masques").doesNotExist());
    }

    private void masquees(String jeton, String id) throws Exception {
        mockMvc.perform(avec(get(BASE + "/{id}", id), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.telephone").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.email").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$._masques", hasItem("telephone")))
                .andExpect(jsonPath("$._masques", hasItem("email")));
    }
}
