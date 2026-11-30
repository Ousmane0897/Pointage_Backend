package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Escalade;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;

import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.terrain.ParametresEscalade;
import com.example.Pointage_Cleanic.migrations.ParametresEscaladeMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Escalade Terrain en paramètres datés (lot 1 / 1c, D7) : migration 0016 clé par clé (un délai à
 * 0 de l'ancien PUT retombe sur le défaut et est signalé), lecture par droit {@code terrain.alertes},
 * saisie datée réservée au super-admin, PUT partiel sans remise à 0 des autres délais.
 */
class ParametresEscaladeIT extends SecuriteITBase {

    private static final String ALERTES = "{\"terrain\":{\"alertes\":true}}";

    @Autowired private ParametresEscaladeMigration migration;
    @Autowired private AlerteService alerteService;
    @Autowired private ParametreService parametres;
    @Autowired private com.example.Pointage_Cleanic.migrations.EcrivainParametresMigration ecrivain;

    @BeforeEach
    void baseSansEscalade() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").regex("^terrain\\.escalade\\.")), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(ParametresEscaladeMigration.ID)), "migration_rapports");
        mongoTemplate.dropCollection(ParametresEscaladeMigration.SOURCE);
        mongoTemplate.dropCollection(ParametresEscaladeMigration.ARCHIVE);
        AlerteService.CLES.forEach(parametres::invalider);
    }

    @Test
    void singleton_repris_cle_par_cle_un_delai_nul_signale() {
        mongoTemplate.save(ParametresEscalade.builder()
                .delaiRetardMinutes(20).delaiAbsenceMinutes(0).delaiEscaladeNiveau1Minutes(40)
                .delaiEscaladeNiveau2Minutes(90)
                .superviseursIds(List.of("sup-1")).responsablesOperationnelsIds(List.of("resp-1"))
                .directionGeneraleIds(List.of("dg-1")).build(), ParametresEscaladeMigration.SOURCE);

        migration.executer();

        ParametresEscalade p = alerteService.parametresA(parametres.aujourdhui());
        assertThat(p.getDelaiRetardMinutes()).isEqualTo(20);
        assertThat(p.getDelaiAbsenceMinutes()).isEqualTo(60); // 0 → défaut du catalogue
        assertThat(p.getDelaiEscaladeNiveau1Minutes()).isEqualTo(40);
        assertThat(p.getDelaiEscaladeNiveau2Minutes()).isEqualTo(90);
        assertThat(p.getSuperviseursIds()).containsExactly("sup-1");
        assertThat(p.getResponsablesOperationnelsIds()).containsExactly("resp-1");
        assertThat(p.getDirectionGeneraleIds()).containsExactly("dg-1");
        assertThat(mongoTemplate.collectionExists(ParametresEscaladeMigration.ARCHIVE)).isTrue();

        org.bson.Document rapport = mongoTemplate.findOne(
                Query.query(Criteria.where("migrationId").is(ParametresEscaladeMigration.ID)), org.bson.Document.class,
                "migration_rapports");
        assertThat(rapport).isNotNull();
        assertThat(rapport.getList("rejets", org.bson.Document.class)).hasSize(1);

        long versions = mongoTemplate.count(Query.query(Criteria.where("cle").regex("^terrain\\.escalade\\.")), Parametre.class);
        migration.executer();
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").regex("^terrain\\.escalade\\.")), Parametre.class))
                .isEqualTo(versions);
    }

    @Test
    void sans_singleton_les_defauts() {
        migration.executer();
        ParametresEscalade p = alerteService.parametresA(parametres.aujourdhui());
        assertThat(List.of(p.getDelaiRetardMinutes(), p.getDelaiAbsenceMinutes(),
                p.getDelaiEscaladeNiveau1Minutes(), p.getDelaiEscaladeNiveau2Minutes())).containsExactly(15, 60, 30, 120);
        assertThat(p.getSuperviseursIds()).isEmpty();
    }

    @Test
    void lecture_terrain_alertes_saisie_super_admin_put_partiel() throws Exception {
        migration.executer();
        verifierAcces(() -> get("/api/terrain/alertes/parametres"), ALERTES, "{\"terrain\":{\"planning\":true}}");

        LocalDate demain = parametres.aujourdhui().plusDays(1);
        String corps = objectMapper.writeValueAsString(Map.of(
                "delaiRetardMinutes", 10, "dateEffet", demain.toString(), "motif", "Alignement sur le CDC §13.4"));
        mockMvc.perform(avec(put("/api/terrain/alertes/parametres"), jetonAvec(ALERTES))
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(put("/api/terrain/alertes/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.delaiRetardMinutes").value(10))
                .andExpect(jsonPath("$.delaiAbsenceMinutes").value(60)); // inchangé, pas remis à 0

        mockMvc.perform(avec(get("/api/terrain/alertes/parametres"), jetonAvec(ALERTES)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.delaiRetardMinutes").value(15))
                .andExpect(jsonPath("$.prochaineDateEffet").value(demain.toString()));
    }

    /**
     * L'écran renvoie toutes ses valeurs : seules celles qui changent deviennent des versions.
     * Une autre valeur déjà programmée à la même date (proposition du CDC) : 409 explicite, et
     * non une erreur 500 de base ; date passée : 422 (refus du moteur traduits par l'advice Terrain).
     */
    @Test
    void ecran_complet_seules_les_valeurs_changees_et_refus_traduits() throws Exception {
        migration.executer();
        LocalDate demain = parametres.aujourdhui().plusDays(1);
        ecrivain.ecrire(Escalade.DELAI_ABSENCE, 15L, demain, OrigineVersion.PROPOSITION_CDC, "Proposition du CDC");
        parametres.invalider(Escalade.DELAI_ABSENCE);

        Map<String, Object> ecranComplet = new java.util.HashMap<>(Map.of(
                "delaiRetardMinutes", 20, "delaiAbsenceMinutes", 60, "delaiEscaladeNiveau1Minutes", 30,
                "delaiEscaladeNiveau2Minutes", 120, "dateEffet", demain.toString(), "motif", "Délai allongé"));
        mockMvc.perform(avec(put("/api/terrain/alertes/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(ecranComplet)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("déjà programmée")));

        ecranComplet.remove("delaiAbsenceMinutes");
        mockMvc.perform(avec(put("/api/terrain/alertes/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(ecranComplet)))
                .andExpect(status().isOk());
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").regex("^terrain\\.escalade\\.")
                .and("origine").is(OrigineVersion.SAISIE.name())), Parametre.class)).isEqualTo(1); // le retard seul
        assertThat(parametres.entierA(Escalade.DELAI_ABSENCE, demain)).isEqualTo(15);

        ecranComplet.put("dateEffet", parametres.aujourdhui().minusDays(1).toString());
        mockMvc.perform(avec(put("/api/terrain/alertes/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(ecranComplet)))
                .andExpect(status().isUnprocessableEntity());
    }
}
