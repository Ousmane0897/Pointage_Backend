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
import java.util.TreeMap;

/**
 * Archivage des collections legacy d'employés (lot 1 / 1d, conception §3.1), ChangeUnit 0033,
 * <b>non transactionnelle</b> (MongoDB interdit {@code renameCollection} dans une transaction, comme
 * la 0026) : {@code employes_complet} devient {@code archive_employes_complet}, {@code employes}
 * devient {@code archive_employes}. Passe après la 0032, qui a rapproché chaque document ou l'a
 * rangé dans {@code rapprochements} ; un cas non tranché ne bloque pas l'archivage (la 0032 sait
 * relire l'archive).
 *
 * <p>Rejouable : une collection source absente, ou une archive déjà présente, n'est pas touchée.
 * Retour arrière (renommage inverse) : procédure de l'annexe 1d de {@code basculement-v3.md}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArchivageEmployesLegacyMigration {

    public static final String ID = "0033-archivage-employes-legacy";

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        Document archivees = new Document();
        for (Map.Entry<String, String> e : new TreeMap<>(EmployesLegacyMigration.ARCHIVES).entrySet()) {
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
