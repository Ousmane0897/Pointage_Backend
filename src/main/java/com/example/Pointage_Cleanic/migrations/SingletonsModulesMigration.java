package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.productionchimie.ParametresProductionChimie;
import com.example.Pointage_Cleanic.entities.stockv2.ParametrageValorisation;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.ProductionChimie;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.List;

/**
 * Deux petits singletons vers les paramètres datés (lot 1 / 1c, D7) :
 * <ul>
 *   <li><b>0017</b> {@code production_chimie_parametres} : la tolérance du contrôle du total ; sans
 *       singleton (jamais créé), le défaut du catalogue (0,1 %) est écrit ;</li>
 *   <li><b>0018</b> {@code stockv2_parametrage_valorisation} : la méthode par défaut. Elle n'est
 *       écrite <b>que si</b> le singleton en portait une : avant 1c, une méthode jamais réglée valait
 *       « non définie » (alerte {@code METHODE_NON_DEFINIE}, FIXE appliqué), et doit le rester.</li>
 * </ul>
 * Versions {@code 2000-01-01}, singletons renommés {@code archive_*}, rapport dans
 * {@code migration_rapports}. Rejouables : une clé déjà renseignée n'est pas réécrite.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SingletonsModulesMigration {

    public static final String ID_CHIMIE = "0017-parametres-production-chimie";
    public static final String ID_VALORISATION = "0018-parametrage-valorisation";
    public static final String SOURCE_CHIMIE = "production_chimie_parametres";
    public static final String SOURCE_VALORISATION = "stockv2_parametrage_valorisation";

    private final EcrivainParametresMigration ecrivain;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void productionChimie() {
        ParametresProductionChimie p = mongoTemplate.collectionExists(SOURCE_CHIMIE)
                ? mongoTemplate.findOne(new Query(), ParametresProductionChimie.class, SOURCE_CHIMIE) : null;
        String source = "déjà renseignée";
        boolean ecrit = false;
        if (!ecrivain.dejaRenseigne(ProductionChimie.TOLERANCE_TOTAL_PCT)) {
            Double tolerance = p != null ? p.getToleranceTotalPct() : null;
            ecrivain.ecrire(ProductionChimie.TOLERANCE_TOTAL_PCT, tolerance != null ? tolerance : 0.1,
                    EcrivainParametresMigration.DEBUT_HISTORIQUE, OrigineVersion.MIGRATION,
                    "Reprise de la tolérance du contrôle du total (singleton production_chimie_parametres)");
            source = tolerance != null ? "singleton" : "défaut du catalogue";
            ecrit = true;
        }
        rapport(ID_CHIMIE, source, ecrit, archiver(SOURCE_CHIMIE));
    }

    public void valorisation() {
        ParametrageValorisation p = mongoTemplate.collectionExists(SOURCE_VALORISATION)
                ? mongoTemplate.findOne(new Query(), ParametrageValorisation.class, SOURCE_VALORISATION) : null;
        String source = "déjà renseignée";
        boolean ecrit = false;
        if (!ecrivain.dejaRenseigne(Stock.METHODE_VALORISATION)) {
            if (p != null && p.getMethodeDefaut() != null) {
                ecrivain.ecrire(Stock.METHODE_VALORISATION, p.getMethodeDefaut().name(),
                        EcrivainParametresMigration.DEBUT_HISTORIQUE, OrigineVersion.MIGRATION,
                        "Reprise de la méthode de valorisation par défaut (singleton stockv2_parametrage_valorisation)");
                source = "singleton";
                ecrit = true;
            } else {
                source = "non définie (aucune version écrite, FIXE appliqué comme avant 1c)";
            }
        }
        rapport(ID_VALORISATION, source, ecrit, archiver(SOURCE_VALORISATION));
    }

    /** Rapport seulement si quelque chose a été fait : un rejeu sur une base migrée n'écrit rien. */
    private void rapport(String id, String source, boolean ecrit, boolean archive) {
        if (!ecrit && !archive) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", id)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("singletonArchive", archive))
                .append("source", source)
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : source {}, singleton archivé : {}", id, source, archive);
    }

    private boolean archiver(String source) {
        String archive = "archive_" + source;
        if (!mongoTemplate.collectionExists(source) || mongoTemplate.collectionExists(archive)) {
            return false;
        }
        mongoTemplate.getCollection(source).renameCollection(
                new com.mongodb.MongoNamespace(mongoTemplate.getDb().getName(), archive));
        return true;
    }
}
