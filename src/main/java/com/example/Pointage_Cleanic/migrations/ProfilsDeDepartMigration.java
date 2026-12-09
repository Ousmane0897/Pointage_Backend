package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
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

/**
 * Profils de départ du CDC §13 (lot 1 / 1g, D9), ChangeUnit 0024 : DIRECTION, ADMIN, responsables
 * de module, superviseur, agent, chimiste, magasinier, commercial, caissier, comptable,
 * expert-comptable ({@link ProfilsDeDepart}). Rejouable : un profil dont le code existe n'est pas
 * réécrit (la Direction a pu le modifier).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProfilsDeDepartMigration {

    public static final String ID = "0024-profils-de-depart";

    private final MongoTemplate mongoTemplate;
    private final CatalogueDroits catalogue;
    private final Clock clock;

    public void executer() {
        List<String> crees = new ArrayList<>();
        for (Profil p : ProfilsDeDepart.tous(catalogue)) {
            if (mongoTemplate.exists(new Query(Criteria.where("code").is(p.getCode())), Profil.class)) {
                continue;
            }
            p.setCreeLe(clock.instant());
            mongoTemplate.insert(p);
            crees.add(p.getCode());
        }
        if (crees.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("profilsCrees", crees.size()))
                .append("sources", new Document("profils", crees))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} profil(s) de départ créé(s)", ID, crees.size());
    }
}
