package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.rh.PalierAncienneteConge;
import com.example.Pointage_Cleanic.entities.rh.ParametresConges;
import com.example.Pointage_Cleanic.migrations.EcrivainParametresMigration;
import com.example.Pointage_Cleanic.migrations.ParametresCongesMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Conges;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Barème des congés en paramètres datés (lot 1 / 1c, D7) : migration 0015 clé par clé (depuis le
 * singleton, ou depuis la propriété {@code app.conges.jours-acquis-par-mois}), barème de chaque
 * exercice lu à son 31/12, saisie datée réservée au super-admin.
 */
@TestPropertySource(properties = "app.conges.jours-acquis-par-mois=3")
class ParametresCongesIT extends SecuriteITBase {

    @Autowired private ParametresCongesMigration migration;
    @Autowired private ParametresCongesService service;
    @Autowired private ParametreService parametres;
    @Autowired private EcrivainParametresMigration ecrivain;

    @BeforeEach
    void baseSansBareme() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").regex("^rh\\.conges\\.")), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(ParametresCongesMigration.ID)), "migration_rapports");
        mongoTemplate.dropCollection(ParametresCongesMigration.SOURCE);
        mongoTemplate.dropCollection(ParametresCongesMigration.ARCHIVE);
        ParametresCongesService.CLES.forEach(parametres::invalider);
    }

    @Test
    void singleton_repris_cle_par_cle_puis_archive() {
        mongoTemplate.save(ParametresConges.builder()
                .joursAcquisParMois(2).supplementEnfantsActif(false).joursParEnfant(2).ageMaxEnfant(15)
                .reserverAuxMeres(false).plafondJoursEnfants(4).supplementAncienneteActif(true)
                .paliersAnciennete(List.of(
                        PalierAncienneteConge.builder().anneesAnciennete(20).joursSupplementaires(3).build(),
                        PalierAncienneteConge.builder().anneesAnciennete(10).joursSupplementaires(1).build()))
                .proratiserSupplements(true).build(), ParametresCongesMigration.SOURCE);

        migration.executer();

        BaremeConges b = service.baremeA(parametres.aujourdhui());
        assertThat(b.joursAcquisParMois()).isEqualTo(2);
        assertThat(b.supplementEnfantsActif()).isFalse();
        assertThat(b.joursParEnfant()).isEqualTo(2);
        assertThat(b.ageMaxEnfant()).isEqualTo(15);
        assertThat(b.reserverAuxMeres()).isFalse();
        assertThat(b.plafondJoursEnfants()).isEqualTo(4);
        assertThat(b.supplementAncienneteActif()).isTrue();
        assertThat(b.paliersAnciennete()).containsExactly(new BaremeConges.Palier(10, 1), new BaremeConges.Palier(20, 3));
        assertThat(b.proratiserSupplements()).isTrue();
        ParametresCongesService.CLES.forEach(cle -> assertThat(parametres.versions(cle)).as(cle).singleElement()
                .satisfies(v -> assertThat(v.origine()).isEqualTo(OrigineVersion.MIGRATION)));
        assertThat(mongoTemplate.collectionExists(ParametresCongesMigration.ARCHIVE)).isTrue();
        assertThat(mongoTemplate.collectionExists(ParametresCongesMigration.SOURCE)).isFalse();

        migration.executer(); // rejeu sans effet
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").regex("^rh\\.conges\\.")), Parametre.class))
                .isEqualTo(ParametresCongesService.CLES.size());
    }

    @Test
    void sans_singleton_la_propriete_et_le_bareme_legal() {
        migration.executer();

        BaremeConges b = service.baremeA(parametres.aujourdhui());
        assertThat(b.joursAcquisParMois()).isEqualTo(3); // propriété app.conges.jours-acquis-par-mois
        BaremeConges legal = BaremeConges.defaut();
        assertThat(b.paliersAnciennete()).isEqualTo(legal.paliersAnciennete());
        assertThat(b.plafondJoursEnfants()).isNull();
        assertThat(b.ageMaxEnfant()).isEqualTo(legal.ageMaxEnfant());
    }

    @Test
    void chaque_exercice_lit_le_bareme_en_vigueur_a_son_31_decembre() {
        migration.executer();
        ecrivain.ecrire(Conges.JOURS_ACQUIS_PAR_MOIS, 3, LocalDate.of(2025, 1, 1), OrigineVersion.MIGRATION, "Barème 2025");

        BaremesParExercice baremes = service.baremesPourCalcul(LocalDate.of(2025, 6, 15));
        assertThat(baremes.pour(2024).joursAcquisParMois()).isEqualTo(3); // propriété du test, version 2000
        assertThat(baremes.pour(2025).joursAcquisParMois()).isEqualTo(3);

        ecrivain.ecrire(Conges.JOURS_ACQUIS_PAR_MOIS, 2, LocalDate.of(2025, 1, 1).minusYears(1), OrigineVersion.MIGRATION,
                "Barème 2024");
        ecrivain.ecrire(Conges.JOURS_ACQUIS_PAR_MOIS, 4, LocalDate.of(2025, 7, 1), OrigineVersion.MIGRATION, "Barème juillet 2025");
        baremes = service.baremesPourCalcul(LocalDate.of(2025, 6, 15));
        assertThat(baremes.pour(2024).joursAcquisParMois()).isEqualTo(2);
        assertThat(baremes.pour(2025).joursAcquisParMois()).isEqualTo(3); // juillet pas encore atteint au 15/06
        assertThat(service.baremesPourCalcul(LocalDate.of(2026, 2, 1)).pour(2025).joursAcquisParMois()).isEqualTo(4);
    }

    @Test
    void saisie_datee_reservee_au_super_admin_avec_motif() throws Exception {
        migration.executer();
        LocalDate demain = parametres.aujourdhui().plusDays(1);
        String corps = objectMapper.writeValueAsString(Map.of(
                "joursParEnfant", 2, "dateEffet", demain.toString(), "motif", "Accord d'entreprise 2027"));

        mockMvc.perform(avec(put("/api/temps-presences/conges/parametres"),
                        jetonUtilisateur("rh.conges@cleanic.sn", com.example.Pointage_Cleanic.Enum.RoleAdmin.RH,
                                "{\"rh\":{\"congesParametres\":true}}", true))
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());

        mockMvc.perform(avec(put("/api/temps-presences/conges/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joursParEnfant").value(2));

        mockMvc.perform(avec(get("/api/temps-presences/conges/parametres"), jetonSansDroit()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joursParEnfant").value(BaremeConges.defaut().joursParEnfant()))
                .andExpect(jsonPath("$.prochaineDateEffet").value(demain.toString()));

        mockMvc.perform(avec(put("/api/temps-presences/conges/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joursParEnfant\":3,\"motif\":\"court\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("PARAMETRE_INVALIDE"));
    }

    /** L'écran envoie -1 quand le plafond « enfants » est vide : accepté (sans plafond). */
    @Test
    void plafond_vide_envoye_par_l_ecran_accepte() throws Exception {
        migration.executer();
        LocalDate dans2Jours = parametres.aujourdhui().plusDays(2);
        String corps = objectMapper.writeValueAsString(Map.of("joursAcquisParMois", 4,
                "plafondJoursEnfants", -1, "dateEffet", dans2Jours.toString(), "motif", "Accord d'entreprise 2027"));

        mockMvc.perform(avec(put("/api/temps-presences/conges/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joursAcquisParMois").value(4));
        assertThat(service.baremeA(dans2Jours).plafondJoursEnfants()).isNull();
    }
}
