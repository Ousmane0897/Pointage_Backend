package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Rh;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration 0019 (lot 1 / 1c, D7) : les propriétés {@code rh.pointage.tolerance-retard-minutes} et
 * {@code rh.import.bulk.max-size}, telles que l'environnement les donne au moment de la migration
 * (ici 12 et 500, comme un réglage du serveur), deviennent des paramètres datés de même valeur ;
 * rejeu sans effet.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz",
        "rh.pointage.tolerance-retard-minutes=12",
        "rh.import.bulk.max-size=500"
})
class ProprietesApplicationMigrationIT extends MongoTestContainer {

    @Autowired private ProprietesApplicationMigration migration;
    @Autowired private ParametreService parametres;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    void baseSansProprietes() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").in(Rh.TOLERANCE_RETARD_MINUTES, Rh.IMPORT_BULK_MAX)),
                Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(ProprietesApplicationMigration.ID)),
                "migration_rapports");
        parametres.invalider(Rh.TOLERANCE_RETARD_MINUTES);
        parametres.invalider(Rh.IMPORT_BULK_MAX);
    }

    @Test
    void valeurs_de_l_environnement_reprises_cle_par_cle() {
        migration.executer();

        assertThat(parametres.entierA(Rh.TOLERANCE_RETARD_MINUTES, parametres.aujourdhui())).isEqualTo(12);
        assertThat(parametres.entierA(Rh.IMPORT_BULK_MAX, parametres.aujourdhui())).isEqualTo(500);
        assertThat(parametres.versions(Rh.TOLERANCE_RETARD_MINUTES)).singleElement()
                .satisfies(v -> assertThat(v.origine()).isEqualTo(OrigineVersion.MIGRATION));

        migration.executer();
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").in(Rh.TOLERANCE_RETARD_MINUTES,
                Rh.IMPORT_BULK_MAX)), Parametre.class)).isEqualTo(2);
        assertThat(mongoTemplate.count(Query.query(Criteria.where("migrationId").is(ProprietesApplicationMigration.ID)),
                "migration_rapports")).isEqualTo(1);
    }
}
