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
import java.util.Map;

/**
 * Archivage des anciennes collections de comptes (lot 1 / 1g), ChangeUnit 0026,
 * <b>non transactionnelle</b> : MongoDB interdit {@code renameCollection} dans une transaction
 * (décision C4). {@code login} devient {@code archive_login}, {@code utilisateur} devient
 * {@code archive_utilisateur}.
 *
 * <p>Rejouable : une collection source absente, ou une archive déjà présente, n'est pas touchée.
 * Le retour arrière (renommage inverse) est décrit pour le prestataire dans
 * {@code docs/exploitation/basculement-v3.md}, annexe 1g.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArchivageComptesMigration {

    public static final String ID = "0026-archivage-comptes";
    public static final Map<String, String> ARCHIVES = Map.of(
            ComptesMigration.LOGIN, "archive_login",
            ComptesMigration.UTILISATEUR, "archive_utilisateur");

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        Document archivees = new Document();
        for (Map.Entry<String, String> e : ARCHIVES.entrySet()) {
            String source = e.getKey();
            String archive = e.getValue();
            if (!mongoTemplate.collectionExists(source) || mongoTemplate.collectionExists(archive)) {
                continue;
            }
            mongoTemplate.getCollection(source).renameCollection(
                    new MongoNamespace(mongoTemplate.getDb().getName(), archive));
            archivees.append(source, archive);
        }
        if (archivees.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("collectionsArchivees", archivees.size()))
                .append("sources", archivees)
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : collections archivées {}", ID, archivees.toJson());
    }
}
