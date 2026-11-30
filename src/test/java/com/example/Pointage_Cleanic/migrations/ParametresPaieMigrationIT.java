package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.rh.ParametresPaie;
import com.example.Pointage_Cleanic.entities.rh.TrancheIr;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Paie;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.rh.ParametresPaieService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration 0014 (lot 1 / 1c, D7) sur un jeu construit : chaque champ du singleton
 * {@code parametres_paie} devient une version 2000-01-01 de sa clé, lue à l'identique (test par
 * clé) ; le singleton est archivé ; un singleton absent donne les défauts du catalogue (ceux de la
 * migration 0010) ; le rejeu est sans effet.
 */
class ParametresPaieMigrationIT extends SecuriteITBase {

    @Autowired private ParametresPaieMigration migration;
    @Autowired private ParametresPaieService service;
    @Autowired private ParametreService parametres;

    @BeforeEach
    void baseSansParametresDePaie() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").regex("^rh\\.paie\\.")), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(ParametresPaieMigration.ID)), "migration_rapports");
        mongoTemplate.dropCollection(ParametresPaieMigration.SOURCE);
        mongoTemplate.dropCollection(ParametresPaieMigration.ARCHIVE);
        cleDePaie().forEach(parametres::invalider);
    }

    private static List<String> cleDePaie() {
        return List.of(Paie.TAUX_IPRES_GENERAL_SALARIE, Paie.TAUX_IPRES_GENERAL_EMPLOYEUR, Paie.PLAFOND_IPRES_GENERAL,
                Paie.TAUX_IPRES_COMPLEMENTAIRE_SALARIE, Paie.TAUX_IPRES_COMPLEMENTAIRE_EMPLOYEUR,
                Paie.PLAFOND_IPRES_COMPLEMENTAIRE, Paie.TAUX_CSS_PF_EMPLOYEUR, Paie.PLAFOND_CSS, Paie.TAUX_AT_MP_DEFAUT,
                Paie.MONTANT_TRIMF_MENSUEL, Paie.JOURS_OUVRABLES_STANDARD, Paie.BAREME_IR);
    }

    @Test
    void valeurs_du_singleton_identiques_cle_par_cle_puis_archive() {
        ParametresPaie avant = ParametresPaie.builder()
                .tauxIpresGeneralSalarie(0.057).tauxIpresGeneralEmployeur(0.085).plafondIpresGeneral(450_000L)
                .tauxIpresComplementaireSalarie(0.025).tauxIpresComplementaireEmployeur(0.037)
                .plafondIpresComplementaire(1_350_000L).tauxCssPrestationsFamilialesEmployeur(0.071)
                .plafondCss(64_000L).tauxAtMpDefaut(0.03).montantTrimfMensuel(1_000L).joursOuvrablesStandardMois(21)
                .baremeIr(List.of(
                        TrancheIr.builder().borneMin(0L).borneMax(700_000L).taux(0.0).build(),
                        TrancheIr.builder().borneMin(700_001L).borneMax(null).taux(0.25).build()))
                .build();
        mongoTemplate.save(avant, ParametresPaieMigration.SOURCE);

        migration.executer();

        ParametresPaie apres = service.pourPeriode(YearMonth.of(2026, 3));
        assertThat(apres.getTauxIpresGeneralSalarie()).isEqualTo(0.057);
        assertThat(apres.getTauxIpresGeneralEmployeur()).isEqualTo(0.085);
        assertThat(apres.getPlafondIpresGeneral()).isEqualTo(450_000L);
        assertThat(apres.getTauxIpresComplementaireSalarie()).isEqualTo(0.025);
        assertThat(apres.getTauxIpresComplementaireEmployeur()).isEqualTo(0.037);
        assertThat(apres.getPlafondIpresComplementaire()).isEqualTo(1_350_000L);
        assertThat(apres.getTauxCssPrestationsFamilialesEmployeur()).isEqualTo(0.071);
        assertThat(apres.getPlafondCss()).isEqualTo(64_000L);
        assertThat(apres.getTauxAtMpDefaut()).isEqualTo(0.03);
        assertThat(apres.getMontantTrimfMensuel()).isEqualTo(1_000L);
        assertThat(apres.getJoursOuvrablesStandardMois()).isEqualTo(21);
        assertThat(apres.getBaremeIr()).hasSize(2);
        assertThat(apres.getBaremeIr().get(1).getBorneMin()).isEqualTo(700_001L);
        assertThat(apres.getBaremeIr().get(1).getBorneMax()).isNull();
        assertThat(apres.getBaremeIr().get(1).getTaux()).isEqualTo(0.25);

        cleDePaie().forEach(cle -> assertThat(parametres.versions(cle)).as(cle).singleElement().satisfies(v -> {
            assertThat(v.dateEffet()).isEqualTo(EcrivainParametresMigration.DEBUT_HISTORIQUE);
            assertThat(v.origine()).isEqualTo(OrigineVersion.MIGRATION);
        }));
        assertThat(mongoTemplate.collectionExists(ParametresPaieMigration.SOURCE)).isFalse();
        assertThat(mongoTemplate.collectionExists(ParametresPaieMigration.ARCHIVE)).isTrue();
    }

    @Test
    void sans_singleton_les_defauts_de_la_migration_0010() {
        migration.executer();

        ParametresPaie p = service.pourPeriode(YearMonth.of(2026, 1));
        assertThat(p.getTauxIpresGeneralSalarie()).isEqualTo(0.056);
        assertThat(p.getPlafondIpresGeneral()).isEqualTo(432_000L);
        assertThat(p.getTauxCssPrestationsFamilialesEmployeur()).isEqualTo(0.07);
        assertThat(p.getMontantTrimfMensuel()).isEqualTo(900L);
        assertThat(p.getJoursOuvrablesStandardMois()).isEqualTo(22);
        assertThat(p.getBaremeIr()).hasSize(6);
        assertThat(p.getBaremeIr().get(5).getTaux()).isEqualTo(0.40);
    }

    @Test
    void rejeu_sans_effet() {
        migration.executer();
        long versions = mongoTemplate.count(Query.query(Criteria.where("cle").regex("^rh\\.paie\\.")), Parametre.class);
        long rapports = mongoTemplate.count(Query.query(Criteria.where("migrationId").is(ParametresPaieMigration.ID)),
                "migration_rapports");

        migration.executer();

        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").regex("^rh\\.paie\\.")), Parametre.class))
                .isEqualTo(versions);
        assertThat(mongoTemplate.count(Query.query(Criteria.where("migrationId").is(ParametresPaieMigration.ID)),
                "migration_rapports")).isEqualTo(rapports);
    }
}
