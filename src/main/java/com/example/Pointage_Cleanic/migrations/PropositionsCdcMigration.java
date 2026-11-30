package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Escalade;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Rh;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Valeurs de départ du CDC §13.4 « Seuils de référence » qui diffèrent de l'existant (lot 1 / 1c,
 * D7), ChangeUnit 0021. Elles sont écrites en <b>versions futures</b>, datées du 1er du mois qui
 * suit l'exécution de la migration, avec {@code origine = PROPOSITION_CDC} : rien ne change le
 * jour de la mise en service, et la Direction confirme (rien à faire) ou annule chaque proposition
 * avant sa date dans « Seuils et listes » (CDC §16 : « les confirmer suffit »).
 *
 * <ul>
 *   <li>tolérance de retard au pointage : 10 min (15 aujourd'hui) ;</li>
 *   <li>stock dormant : 90 jours (6 mois appliqués aujourd'hui) ;</li>
 *   <li>écart d'inventaire toléré : 1 % (5 % proposés aujourd'hui à la planification) ;</li>
 *   <li>alerte d'absence de pointage : 15 min (60 aujourd'hui, escalade Terrain).</li>
 * </ul>
 * Correspondances non retenues (voir docs/refonte/1c-parametres.md) : le délai d'alerte de retard
 * Terrain (15 min, qui n'est pas la tolérance), la marge de contrat à 15 % (égale à l'existant),
 * l'écart de rendement de production (5 %, sans paramètre existant).
 *
 * <p>Rejouable : une clé qui a déjà une proposition du CDC (même annulée par la Direction) n'en
 * reçoit pas d'autre.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PropositionsCdcMigration {

    public static final String ID = "0021-propositions-cdc";
    public static final String MOTIF = "Valeur de départ du CDC §13.4, à confirmer par la Direction";

    /** Clé → valeur proposée par le CDC §13.4. */
    public static final Map<String, Object> PROPOSITIONS = propositions();

    private static Map<String, Object> propositions() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(Rh.TOLERANCE_RETARD_MINUTES, 10L);
        m.put(Stock.DORMANCE, "P90D");
        m.put(Stock.ECART_INVENTAIRE_DEFAUT_PCT, 1.0);
        m.put(Escalade.DELAI_ABSENCE, 15L);
        return m;
    }

    private final EcrivainParametresMigration ecrivain;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        LocalDate dateEffet = YearMonth.now(clock).plusMonths(1).atDay(1);
        Map<String, Object> ecrites = new LinkedHashMap<>();
        PROPOSITIONS.forEach((cle, valeur) -> {
            boolean dejaProposee = mongoTemplate.exists(Query.query(Criteria.where("cle").is(cle)
                    .and("origine").is(OrigineVersion.PROPOSITION_CDC.name())), Parametre.class);
            if (!dejaProposee && ecrivain.ecrire(cle, valeur, dateEffet, OrigineVersion.PROPOSITION_CDC, MOTIF)) {
                ecrites.put(cle, valeur);
            }
        });
        if (ecrites.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("dateEffet", dateEffet.toString())
                .append("comptages", new Document("propositions", ecrites.size()))
                .append("valeurs", new Document(new LinkedHashMap<>(ecrites)))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} proposition(s) du CDC §13.4 programmée(s) au {}", ID, ecrites.size(), dateEffet);
    }
}
