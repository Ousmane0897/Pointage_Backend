package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.terrain.ParametresEscalade;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.DefinitionParametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Escalade;
import com.example.Pointage_Cleanic.services.terrain.AlerteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Paramètres d'escalade Terrain vers les paramètres datés (lot 1 / 1c, D7), ChangeUnit 0016.
 *
 * <p>Source : le singleton {@code terrain_parametres_escalade} s'il existe (un délai à 0, écrit
 * par l'ancien {@code PUT} quand un champ manquait, retombe sur le défaut du catalogue, et le cas
 * est signalé dans le rapport) ; sinon les défauts du catalogue (15 / 60 / 30 / 120 min, aucun
 * destinataire). Versions {@code 2000-01-01}, singleton renommé {@value #ARCHIVE}. Rejouable.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParametresEscaladeMigration {

    public static final String ID = "0016-parametres-escalade";
    public static final String SOURCE = "terrain_parametres_escalade";
    public static final String ARCHIVE = "archive_terrain_parametres_escalade";

    private final EcrivainParametresMigration ecrivain;
    private final CatalogueParametres catalogue;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        ParametresEscalade singleton = mongoTemplate.collectionExists(SOURCE)
                ? mongoTemplate.findOne(new Query(), ParametresEscalade.class, SOURCE)
                : null;
        Map<String, Object> valeurs = new LinkedHashMap<>();
        List<Document> rejets = new java.util.ArrayList<>();
        if (singleton != null) {
            delai(valeurs, rejets, Escalade.DELAI_RETARD, singleton.getDelaiRetardMinutes());
            delai(valeurs, rejets, Escalade.DELAI_ABSENCE, singleton.getDelaiAbsenceMinutes());
            delai(valeurs, rejets, Escalade.DELAI_NIVEAU_1, singleton.getDelaiEscaladeNiveau1Minutes());
            delai(valeurs, rejets, Escalade.DELAI_NIVEAU_2, singleton.getDelaiEscaladeNiveau2Minutes());
            valeurs.put(Escalade.DESTINATAIRES, AlerteService.destinataires(singleton.getSuperviseursIds(),
                    singleton.getResponsablesOperationnelsIds(), singleton.getDirectionGeneraleIds()));
        }

        Map<String, String> ecrites = new LinkedHashMap<>();
        for (DefinitionParametre d : catalogue.duModule("terrain")) {
            if (!d.cle().startsWith("terrain.escalade.") || ecrivain.dejaRenseigne(d.cle())) {
                continue;
            }
            Object v = valeurs.get(d.cle());
            ecrivain.ecrire(d.cle(), v != null ? v : d.valeurParDefaut(), EcrivainParametresMigration.DEBUT_HISTORIQUE,
                    OrigineVersion.MIGRATION, "Reprise des paramètres d'escalade (singleton terrain_parametres_escalade)");
            ecrites.put(d.cle(), v != null ? "singleton" : "défaut du catalogue");
        }
        boolean archive = archiver();
        if (ecrites.isEmpty() && !archive) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("cles", ecrites.size()).append("singletonArchive", archive))
                .append("sources", new Document(new LinkedHashMap<>(ecrites)))
                .append("rejets", rejets), "migration_rapports");
        log.info("{} : {} clé(s) d'escalade reprises, {} délai(s) à 0 remplacés, singleton archivé : {}",
                ID, ecrites.size(), rejets.size(), archive);
    }

    /** Un délai à 0 (ou négatif) vient d'un champ omis par l'ancien PUT : défaut du catalogue, signalé. */
    private static void delai(Map<String, Object> valeurs, List<Document> rejets, String cle, int minutes) {
        if (minutes > 0) {
            valeurs.put(cle, (long) minutes);
        } else {
            rejets.add(new Document("collection", SOURCE).append("champ", cle).append("valeur", minutes)
                    .append("motif", "délai nul ou négatif (champ omis par l'ancien PUT) : défaut du catalogue appliqué"));
        }
    }

    private boolean archiver() {
        if (!mongoTemplate.collectionExists(SOURCE) || mongoTemplate.collectionExists(ARCHIVE)) {
            return false;
        }
        mongoTemplate.getCollection(SOURCE).renameCollection(
                new com.mongodb.MongoNamespace(mongoTemplate.getDb().getName(), ARCHIVE));
        return true;
    }
}
