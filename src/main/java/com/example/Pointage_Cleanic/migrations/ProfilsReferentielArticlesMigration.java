package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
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
import java.util.Map;

/**
 * ChangeUnit 0047 (lot 1 / 1e) : nouveau droit {@code referentiels.articles}. Sur une base où la
 * 0024 est déjà passée, les profils de départ qui le reçoivent ({@link ProfilsDeDepart} : ceux qui
 * lisent les référentiels, et DIRECTION) sont portés au niveau prévu. Une base neuve n'a rien à
 * faire : la 0024 crée les profils complets.
 *
 * <p>Ne fait que <b>monter</b> un niveau, jamais le baisser ; les profils {@code MIGRE-n} et ceux
 * créés à l'écran ne sont pas touchés (leurs comptes lisent le référentiel par leur module).
 * Rejouable.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProfilsReferentielArticlesMigration {

    public static final String ID = "0047-profils-referentiel-articles";
    static final String CLE = "referentiels.articles";

    private final MongoTemplate mongoTemplate;
    private final CatalogueDroits catalogue;
    private final Clock clock;

    public void executer() {
        List<String> releves = new ArrayList<>();
        for (Profil depart : ProfilsDeDepart.tous(catalogue)) {
            NiveauDroit requis = depart.droitsParCle().getOrDefault(CLE, NiveauDroit.AUCUN);
            if (requis == NiveauDroit.AUCUN) {
                continue;
            }
            Profil enBase = mongoTemplate.findOne(new Query(Criteria.where("code").is(depart.getCode())), Profil.class);
            if (enBase == null) {
                continue;
            }
            Map<String, NiveauDroit> droits = enBase.droitsParCle();
            if (droits.getOrDefault(CLE, NiveauDroit.AUCUN).auMoins(requis)) {
                continue;
            }
            droits.put(CLE, requis);
            enBase.setDroits(Profil.versListe(droits));
            enBase.setModifieLe(clock.instant());
            mongoTemplate.save(enBase);
            releves.add(enBase.getCode());
        }
        if (releves.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("profilsReleves", releves.size()))
                .append("sources", new Document("profils", releves))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} profil(s) relevé(s) sur {}", ID, releves.size(), CLE);
    }
}
