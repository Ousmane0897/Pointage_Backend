package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.droits.ProfilsDeDepart;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * ChangeUnit 0027 (lot 1 / 1g, point d'arrêt 2 du 02/12) : porte le profil DIRECTION déjà créé
 * par la 0024 au niveau de {@link ProfilsDeDepart#DECISIONS_DIRECTION}. Ajout de ce jour :
 * {@code terrain.alertes} en SAISIE, pour que la Direction traite ou justifie une alerte Terrain
 * qui lui est escaladée (CDC §6.4).
 *
 * <p>Ne fait que <b>monter</b> un niveau, jamais le baisser (un second compte DIRECTION a pu le
 * relever). Rejouable : sans effet si les niveaux sont déjà atteints, sans profil DIRECTION
 * (base neuve : la 0024 le crée complet).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DecisionsDirectionMigration {

    public static final String ID = "0027-decisions-direction";

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        Profil direction = mongoTemplate.findOne(new Query(Criteria.where("code").is(Profil.DIRECTION)), Profil.class);
        if (direction == null) {
            return;
        }
        Map<String, NiveauDroit> droits = direction.droitsParCle();
        List<String> releves = new ArrayList<>();
        ProfilsDeDepart.DECISIONS_DIRECTION.forEach((cle, requis) -> {
            NiveauDroit actuel = droits.getOrDefault(cle, NiveauDroit.AUCUN);
            if (!actuel.auMoins(requis)) {
                droits.put(cle, requis);
                releves.add(cle + " : " + actuel + " → " + requis);
            }
        });
        if (releves.isEmpty()) {
            return;
        }
        direction.setDroits(Profil.versListe(droits));
        direction.setModifieLe(clock.instant());
        mongoTemplate.save(direction);
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("droitsReleves", releves.size()))
                .append("sources", new Document("DIRECTION", releves))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : profil DIRECTION relevé ({})", ID, releves);
    }
}
