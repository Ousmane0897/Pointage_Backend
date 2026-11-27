package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.DefinitionParametre;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Seuils du module Stock vers les paramètres datés (lot 1 / 1c, D7), ChangeUnit 0020.
 *
 * <p>Reprend en version {@code 2000-01-01} (auteur « migration ») les valeurs <b>appliquées</b>
 * avant 1c, qui sont les défauts du catalogue :
 * <ul>
 *   <li>serveur : dérive 20 % / 40 %, marge minimale 15 %, écart de coût anormal 50 %, 3 mois de
 *       consommation pour l'approvisionnement ;</li>
 *   <li>dormance : <b>6 mois</b> et non les 3 du serveur, qui n'étaient qu'un repli : l'écran du
 *       tableau de bord envoyait toujours {@code moisDormance=6} ;</li>
 *   <li>valeurs qui n'existaient que dans le front : écart d'inventaire proposé 5 %, plafonds 90 %
 *       et 100 %, surconsommation 30 %.</li>
 * </ul>
 * Rejouable : une clé déjà renseignée n'est pas réécrite ; le rapport n'est écrit que si quelque
 * chose l'a été.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SeuilsStockMigration {

    public static final String ID = "0020-seuils-stock";

    private final EcrivainParametresMigration ecrivain;
    private final CatalogueParametres catalogue;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        List<String> ecrites = new ArrayList<>();
        for (DefinitionParametre d : catalogue.duModule("stock")) {
            if (ecrivain.dejaRenseigne(d.cle())) {
                continue;
            }
            ecrivain.ecrire(d.cle(), d.valeurParDefaut(), EcrivainParametresMigration.DEBUT_HISTORIQUE,
                    OrigineVersion.MIGRATION, "Reprise des seuils Stock appliqués avant 1c");
            ecrites.add(d.cle());
        }
        if (ecrites.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("cles", ecrites.size()))
                .append("cles", ecrites)
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} seuil(s) Stock repris dans parametres", ID, ecrites.size());
    }
}
