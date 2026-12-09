package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ChangeUnit 0029 (lot 1 / 1d) : version initiale posée sur les sites d'avant 1d, pour que le code
 * muni de {@code @Version} les réenregistre sans insertion en double ; rapport sans donnée
 * personnelle ; rejeu sans effet.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class SitesReferentielMigrationIT extends MongoTestContainer {

    @Autowired
    private SitesReferentielMigration migration;
    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void preparer() {
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^MIG29-")), SiteClient.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(SitesReferentielMigration.ID)), RapportMigration.COLLECTION);
        // Sites au format d'avant 1d : ni version, ni client.
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("code", "MIG29-A").append("nom", "Ancien A")
                .append("actif", true).append("coordonnees", new Document("latitude", 14.7).append("longitude", -17.4)));
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("code", "MIG29-B").append("nom", "Ancien B")
                .append("actif", false));
    }

    @Test
    void version_initiale_posee_rapport_ecrit_et_rejeu_sans_effet() {
        migration.executer();

        SiteClient a = mongoTemplate.findOne(new Query(Criteria.where("code").is("MIG29-A")), SiteClient.class);
        assertThat(a.getVersion()).isZero();
        a.setNom("Ancien A renommé");
        mongoTemplate.save(a);
        assertThat(mongoTemplate.count(new Query(Criteria.where("code").is("MIG29-A")), SiteClient.class))
                .as("mise à jour, pas d'insertion en double").isEqualTo(1);
        assertThat(mongoTemplate.findOne(new Query(Criteria.where("code").is("MIG29-A")), SiteClient.class).getVersion()).isEqualTo(1L);

        Document rapport = dernierRapport();
        Document comptages = rapport.get("comptages", Document.class);
        assertThat(comptages.getInteger("versionInitialePosee")).isGreaterThanOrEqualTo(2);
        assertThat(comptages.getInteger("sansClient")).isGreaterThanOrEqualTo(2);
        assertThat(comptages.getInteger("sansGps")).isGreaterThanOrEqualTo(1);
        assertThat(comptages.getInteger("inactifs")).isGreaterThanOrEqualTo(1);
        assertThat(rapport.toJson()).doesNotContain("Ancien");

        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(SitesReferentielMigration.ID)), RapportMigration.COLLECTION);
        migration.executer();
        assertThat(dernierRapport().get("comptages", Document.class).getInteger("versionInitialePosee"))
                .as("rejeu : rien à poser").isZero();
        assertThat(mongoTemplate.findOne(new Query(Criteria.where("code").is("MIG29-A")), SiteClient.class).getVersion())
                .as("rejeu : version inchangée").isEqualTo(1L);
    }

    private Document dernierRapport() {
        return mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(SitesReferentielMigration.ID))
                .with(Sort.by(Sort.Direction.DESC, "le")), Document.class, RapportMigration.COLLECTION);
    }
}
