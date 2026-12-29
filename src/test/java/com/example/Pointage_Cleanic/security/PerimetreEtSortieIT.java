package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.config.OutboxDeTest;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.services.comptes.DesactivationsProgrammees;
import com.example.Pointage_Cleanic.services.evenements.DispatcherEvenements;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * {@code PerimetreIT} et {@code EmployeSortiIT} du plan (lot 1 / 1g) :
 * <ul>
 *   <li>périmètre par sites (C6 : vide = tous les sites) appliqué aux sites et aux employés ;</li>
 *   <li>sortie d'un employé : compte désactivé le jour même (jeton suivant en 403), ou désactivation
 *       programmée pour une date future.</li>
 * </ul>
 */
class PerimetreEtSortieIT extends SecuriteITBase {

    @Autowired DispatcherEvenements dispatcher;
    @Autowired DesactivationsProgrammees desactivationsProgrammees;

    private String site(String code, String nom) {
        mongoTemplate.remove(new Query(Criteria.where("code").is(code)), SiteClient.class);
        return mongoTemplate.save(SiteClient.builder().code(code).nom(nom).actif(true).build()).getId();
    }

    private String avecPerimetre(String email, Map<String, NiveauDroit> droits, List<String> sites) {
        Compte c = compte(email, profilDeTest(droits, Set.of()));
        c.getPerimetre().setSiteIds(new ArrayList<>(sites));
        mongoTemplate.save(c);
        serviceDroits.invaliderTout();
        return jeton(mongoTemplate.findById(c.getId(), Compte.class));
    }

    @Test
    void perimetre_restreint_aux_sites_et_aux_agents_de_ces_sites() throws Exception {
        String a = site("PERIM-A", "Perimetre Site A");
        String b = site("PERIM-B", "Perimetre Site B");
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", new Document("$in", List.of("perim-d1", "perim-d2"))));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", "perim-d1").append("matricule", "PERIM-1")
                .append("nom", "Agent").append("prenom", "Du site A").append("siteAffecte", "Perimetre Site A").append("statut", "ACTIF")
                .append("affectations", List.of(new Document("site", "Perimetre Site A").append("siteId", a))));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", "perim-d2").append("matricule", "PERIM-2")
                .append("nom", "Agent").append("prenom", "Du site B").append("siteAffecte", "Perimetre Site B").append("statut", "ACTIF")
                .append("affectations", List.of(new Document("site", "Perimetre Site B").append("siteId", b))));

        String restreint = avecPerimetre("superviseur.perimetre@cleanic.sn",
                Map.of("terrain.sitesClients", NiveauDroit.LECTURE, "rh.dossierEmploye", NiveauDroit.LECTURE), List.of(a));

        JsonNode sites = objectMapper.readTree(mockMvc.perform(avec(get("/api/terrain/sites-clients").param("size", "500"), restreint))
                .andReturn().getResponse().getContentAsString());
        List<String> codes = new ArrayList<>();
        sites.get("content").forEach(s -> codes.add(s.get("code").asText()));
        assertThat(codes).contains("PERIM-A").doesNotContain("PERIM-B");
        assertThat(mockMvc.perform(avec(get("/api/terrain/sites-clients/{id}", b), restreint)).andReturn().getResponse().getStatus())
                .isEqualTo(404);

        String employes = mockMvc.perform(avec(get("/api/gestion-personnel/employes").param("q", "PERIM-").param("size", "50"), restreint))
                .andReturn().getResponse().getContentAsString();
        assertThat(employes).contains("PERIM-1").doesNotContain("PERIM-2");
        assertThat(mockMvc.perform(avec(get("/api/gestion-personnel/employes/{id}", "perim-d2"), restreint))
                .andReturn().getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void perimetre_vide_voit_tous_les_sites() throws Exception {
        site("PERIM-C", "Perimetre Site C");
        site("PERIM-D", "Perimetre Site D");
        String tous = avecPerimetre("tous.sites@cleanic.sn", Map.of("terrain.sitesClients", NiveauDroit.LECTURE), List.of());

        String sites = mockMvc.perform(avec(get("/api/terrain/sites-clients").param("size", "500"), tous))
                .andReturn().getResponse().getContentAsString();
        assertThat(sites).contains("PERIM-C").contains("PERIM-D");
    }

    @Test
    void sortie_aujourd_hui_le_compte_est_desactive_et_le_jeton_suivant_refuse() throws Exception {
        String dossier = "sortie-1g-d1";
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", dossier));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", dossier).append("matricule", "SORT-1")
                .append("nom", "Sortant").append("prenom", "Awa").append("statut", "ACTIF").append("agentId", "9871").append("version", 0L));
        Compte employe = compte("sortant.1g@cleanic.sn", profilDeTest(Map.of("dashboard", NiveauDroit.LECTURE), Set.of()));
        employe.setEmployeId(dossier);
        mongoTemplate.save(employe);
        String jetonEmploye = jeton(mongoTemplate.findById(employe.getId(), Compte.class));
        String rh = jetonCompte("rh.sorties@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.SAISIE), Set.of());

        assertThat(mockMvc.perform(avec(put("/api/gestion-personnel/employes/{id}/statut", dossier), rh)
                .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"SORTI\"}")).andReturn().getResponse().getStatus())
                .isEqualTo(200);
        OutboxDeTest.traiterJusquaEpuisement(dispatcher);

        assertThat(mongoTemplate.findById(employe.getId(), Compte.class).isActif()).isFalse();
        serviceDroits.invaliderTout();
        assertThat(mockMvc.perform(avec(get("/api/moi/droits"), jetonEmploye)).andReturn().getResponse().getContentAsString())
                .contains("COMPTE_DESACTIVE");
    }

    @Test
    void sortie_future_desactivation_programmee_ce_jour_la() throws Exception {
        String dossier = "sortie-1g-d2";
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", dossier));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", dossier).append("matricule", "SORT-2")
                .append("nom", "Sortant").append("prenom", "Moussa").append("statut", "ACTIF").append("agentId", "9872").append("version", 0L));
        Compte employe = compte("sortant.futur.1g@cleanic.sn");
        employe.setEmployeId(dossier);
        mongoTemplate.save(employe);
        String rh = jetonCompte("rh.sorties@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.SAISIE), Set.of());
        LocalDate dans10Jours = LocalDate.now().plusDays(10);

        mockMvc.perform(avec(put("/api/gestion-personnel/employes/{id}/statut", dossier), rh)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"SORTI\",\"dateSortie\":\"" + dans10Jours + "\"}"));
        OutboxDeTest.traiterJusquaEpuisement(dispatcher);

        Compte programme = mongoTemplate.findById(employe.getId(), Compte.class);
        assertThat(programme.isActif()).as("encore actif avant la date").isTrue();
        assertThat(programme.getDesactivationProgrammeeLe()).isEqualTo(dans10Jours);

        programme.setDesactivationProgrammeeLe(LocalDate.now());
        mongoTemplate.save(programme);
        desactivationsProgrammees.appliquer();
        assertThat(mongoTemplate.findById(employe.getId(), Compte.class).isActif()).isFalse();
    }
}
