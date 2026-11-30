package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Rh;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.core.env.Environment;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Propriétés de {@code application.yml} vers les paramètres datés (lot 1 / 1c, D7), ChangeUnit 0019 :
 * <ul>
 *   <li>{@code rh.pointage.tolerance-retard-minutes} (variable {@code RH_POINTAGE_TOLERANCE_RETARD_MINUTES})
 *       → {@code rh.pointage.toleranceRetardMinutes} ;</li>
 *   <li>{@code rh.import.bulk.max-size} (variable {@code RH_IMPORT_BULK_MAX_SIZE})
 *       → {@code rh.import.bulkMaxSize}.</li>
 * </ul>
 * La valeur reprise est celle que l'environnement donne au moment de la migration (un réglage du
 * serveur est conservé alors que les propriétés quittent les fichiers), sinon le défaut du
 * catalogue (15 et 1000, valeurs des anciens fichiers). Versions {@code 2000-01-01}, rapport,
 * rejouable.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProprietesApplicationMigration {

    public static final String ID = "0019-proprietes-application";

    /** Clé du paramètre → (propriété Spring, variable d'environnement). */
    static final Map<String, String[]> SOURCES = Map.of(
            Rh.TOLERANCE_RETARD_MINUTES, new String[]{"rh.pointage.tolerance-retard-minutes", "RH_POINTAGE_TOLERANCE_RETARD_MINUTES"},
            Rh.IMPORT_BULK_MAX, new String[]{"rh.import.bulk.max-size", "RH_IMPORT_BULK_MAX_SIZE"});

    private final EcrivainParametresMigration ecrivain;
    private final CatalogueParametres catalogue;
    private final Environment environment;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        Map<String, String> ecrites = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> e : SOURCES.entrySet()) {
            String cle = e.getKey();
            if (ecrivain.dejaRenseigne(cle)) {
                continue;
            }
            String brut = environment.getProperty(e.getValue()[1], environment.getProperty(e.getValue()[0]));
            Object valeur = brut != null && !brut.isBlank() ? Long.parseLong(brut.trim())
                    : catalogue.definition(cle).valeurParDefaut();
            ecrivain.ecrire(cle, valeur, EcrivainParametresMigration.DEBUT_HISTORIQUE, OrigineVersion.MIGRATION,
                    "Reprise de la propriété " + e.getValue()[0] + " (application.yml)");
            ecrites.put(cle, brut != null && !brut.isBlank() ? "environnement : " + valeur : "défaut du catalogue : " + valeur);
        }
        if (ecrites.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("cles", ecrites.size()))
                .append("sources", new Document(new LinkedHashMap<>(ecrites)))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {}", ID, ecrites);
    }
}
