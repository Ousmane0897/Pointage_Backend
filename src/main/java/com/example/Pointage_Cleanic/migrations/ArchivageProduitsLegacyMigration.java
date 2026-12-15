package com.example.Pointage_Cleanic.migrations;

import com.mongodb.MongoNamespace;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.List;

/**
 * Archivage de l'ancien catalogue (lot 1 / 1e, conception §3.3), ChangeUnit 0042, <b>non
 * transactionnelle</b> (MongoDB interdit {@code renameCollection} dans une transaction) :
 * {@code produits} devient {@code archive_produits}, avec ses index. Passe après la 0041 ; un cas non
 * tranché ne bloque pas l'archivage (la 0041 sait relire l'archive).
 *
 * <p>Rejouable : source absente, ou archive déjà présente, rien. Retour arrière (renommage inverse) :
 * annexe 1e de {@code basculement-v3.md}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArchivageProduitsLegacyMigration {

    public static final String ID = "0042-archivage-produits-legacy";

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        if (!mongoTemplate.collectionExists(ArticlesLegacyMigration.SOURCE)
                || mongoTemplate.collectionExists(ArticlesLegacyMigration.ARCHIVE)) {
            return;
        }
        mongoTemplate.getCollection(ArticlesLegacyMigration.SOURCE).renameCollection(
                new MongoNamespace(mongoTemplate.getDb().getName(), ArticlesLegacyMigration.ARCHIVE));
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("collectionsArchivees", 1))
                .append("sources", new Document(ArticlesLegacyMigration.SOURCE, ArticlesLegacyMigration.ARCHIVE))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} archivée en {}", ID, ArticlesLegacyMigration.SOURCE, ArticlesLegacyMigration.ARCHIVE);
    }
}
