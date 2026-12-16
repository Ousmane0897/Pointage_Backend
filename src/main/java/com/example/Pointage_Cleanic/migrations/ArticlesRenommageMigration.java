package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.mongodb.MongoNamespace;
import com.mongodb.client.model.RenameCollectionOptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.List;

/**
 * Catalogue unique (lot 1 / 1e, D8, conception §3.3 étape 1), ChangeUnit 0039, <b>non
 * transactionnelle</b> ({@code renameCollection} est interdit dans une transaction) :
 * {@code stockv2_produits} devient {@code articles}. Les identifiants et les index sont conservés :
 * aucune référence (mouvements, bons, soldes, historique de coût, plafonds) n'est à réécrire.
 *
 * <p>Rejouable : source absente, rien à faire. Une collection {@code articles} vide (créée par un
 * démarrage antérieur) est remplacée ; une collection {@code articles} non vide alors que la source
 * existe encore refuse le démarrage : aucune fusion silencieuse (§3.0 règle 1).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArticlesRenommageMigration {

    public static final String ID = "0039-articles-renommage";
    public static final String SOURCE = "stockv2_produits";

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        if (!mongoTemplate.collectionExists(SOURCE)) {
            return;
        }
        boolean cibleExiste = mongoTemplate.collectionExists(ProduitStock.COLLECTION);
        if (cibleExiste && mongoTemplate.getCollection(ProduitStock.COLLECTION).countDocuments() > 0) {
            throw new IllegalStateException(ID + " : « " + SOURCE + " » et « " + ProduitStock.COLLECTION
                    + " » contiennent toutes deux des documents ; aucune fusion automatique. "
                    + "Voir l'annexe 1e de basculement-v3.md.");
        }
        long documents = mongoTemplate.getCollection(SOURCE).countDocuments();
        mongoTemplate.getCollection(SOURCE).renameCollection(
                new MongoNamespace(mongoTemplate.getDb().getName(), ProduitStock.COLLECTION),
                new RenameCollectionOptions().dropTarget(cibleExiste));
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("articles", (int) documents))
                .append("sources", new Document(SOURCE, ProduitStock.COLLECTION))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} renommée en {} ({} documents)", ID, SOURCE, ProduitStock.COLLECTION, documents);
    }
}
