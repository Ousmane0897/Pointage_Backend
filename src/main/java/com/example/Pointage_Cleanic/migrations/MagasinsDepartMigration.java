package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.stockv2.Magasin;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.List;

/**
 * Magasins de départ (lot 1 / 1e, conception §3.3, Q5), ChangeUnit 0046, transactionnelle et
 * rejouable : {@code MAG-CENTRAL} (CENTRAL) et {@code MAG-ATELIER} (ATELIER), créés s'ils
 * n'existent pas (par code).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MagasinsDepartMigration {

    public static final String ID = "0046-magasins-depart";
    static final List<String[]> DEPART = List.of(
            new String[]{"MAG-CENTRAL", "Magasin central", "CENTRAL"},
            new String[]{"MAG-ATELIER", "Atelier de production", "ATELIER"});

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final Clock clock;

    public void executer() {
        var magasins = mongoTemplate.getCollection(Magasin.COLLECTION);
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (String[] m : DEPART) {
            if (magasins.countDocuments(new Document("code", m[0])) > 0) {
                continue;
            }
            Date maintenant = Date.from(clock.instant());
            magasins.insertOne(new Document("code", m[0]).append("libelle", m[1]).append("type", m[2])
                    .append("actif", true).append("version", 0L).append("creePar", ID)
                    .append("createdAt", maintenant).append("updatedAt", maintenant));
            c.compter("magasinsCrees");
        }
        if (c.comptages().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }
}
