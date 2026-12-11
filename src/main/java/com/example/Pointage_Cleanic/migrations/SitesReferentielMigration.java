package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Référentiel site (lot 1 / 1d, D8), ChangeUnit 0029, transactionnelle : pose {@code version = 0}
 * sur les sites existants avant que le code muni de {@code @Version} ne les réenregistre (même
 * raison que la 0011). Rapport : nombre de sites, sites sans client, sans GPS, inactifs, pour
 * préparer 1f (client obligatoire) et le lot 2 (pointage par GPS). Rejouable : sur une base déjà
 * migrée, rien n'est écrit, pas même le rapport.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SitesReferentielMigration {

    public static final String ID = "0029-sites-referentiel";
    static final String COLLECTION = "sites_clients";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        long versionnes = mongoTemplate.updateMulti(Query.query(Criteria.where("version").exists(false)),
                Update.update("version", 0L), COLLECTION).getModifiedCount();
        long total = mongoTemplate.count(new Query(), COLLECTION);
        if (versionnes == 0) {
            return; // déjà migrée : aucune écriture, rapport compris
        }
        RapportMigration.Contenu c = new RapportMigration.Contenu()
                .fixer("sites", (int) total)
                .fixer("versionInitialePosee", (int) versionnes)
                .fixer("sansClient", (int) mongoTemplate.count(Query.query(new Criteria().orOperator(
                        Criteria.where("clientId").exists(false), Criteria.where("clientId").isNull(),
                        Criteria.where("clientId").is(""))), COLLECTION))
                .fixer("sansGps", (int) mongoTemplate.count(Query.query(new Criteria().orOperator(
                        Criteria.where("coordonnees.latitude").exists(false),
                        Criteria.where("coordonnees.latitude").isNull())), COLLECTION))
                .fixer("inactifs", (int) mongoTemplate.count(Query.query(Criteria.where("actif").is(false)), COLLECTION));
        rapport.ecrire(ID, c);
        log.info("{} : {} site(s), version initiale posée sur {}", ID, total, versionnes);
    }
}
