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
 * ChangeUnit 0054 (lot 1 / 1f), comme la 0047 : nouveaux droits des tiers ({@code commercial.*},
 * {@code finances.*}, {@code referentiels.clients}, {@code referentiels.fournisseurs}). Sur une base où
 * la 0024 est déjà passée, les profils de départ qui les reçoivent ({@link ProfilsDeDepart} : ceux qui
 * lisent les référentiels, Commercial et Finances, DIRECTION avec VALIDATION sur
 * {@code commercial.contrats}) sont portés au niveau prévu. Une base neuve n'a rien à faire : la 0024
 * crée les profils complets.
 *
 * <p>Ne fait que <b>monter</b> un niveau, jamais le baisser ; les profils {@code MIGRE-n} et ceux
 * créés à l'écran ne sont pas touchés ; les droits sensibles ne changent pas. Rejouable.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProfilsTiersMigration {

    public static final String ID = "0054-profils-tiers";

    private final MongoTemplate mongoTemplate;
    private final CatalogueDroits catalogue;
    private final Clock clock;

    /** Sous-rubriques ajoutées par 1f. */
    public List<String> cles() {
        List<String> cles = new ArrayList<>(catalogue.clesDuModule("commercial"));
        cles.addAll(catalogue.clesDuModule("finances"));
        cles.add("referentiels.clients");
        cles.add("referentiels.fournisseurs");
        return cles;
    }

    public void executer() {
        List<String> cles = cles();
        List<String> releves = new ArrayList<>();
        int droits = 0;
        for (Profil depart : ProfilsDeDepart.tous(catalogue)) {
            Profil enBase = mongoTemplate.findOne(new Query(Criteria.where("code").is(depart.getCode())), Profil.class);
            if (enBase == null) {
                continue;
            }
            Map<String, NiveauDroit> prevus = depart.droitsParCle();
            Map<String, NiveauDroit> actuels = enBase.droitsParCle();
            int avant = droits;
            for (String cle : cles) {
                NiveauDroit requis = prevus.getOrDefault(cle, NiveauDroit.AUCUN);
                if (requis == NiveauDroit.AUCUN || actuels.getOrDefault(cle, NiveauDroit.AUCUN).auMoins(requis)) {
                    continue;
                }
                actuels.put(cle, requis);
                droits++;
            }
            if (droits == avant) {
                continue;
            }
            enBase.setDroits(Profil.versListe(actuels));
            enBase.setModifieLe(clock.instant());
            mongoTemplate.save(enBase);
            releves.add(enBase.getCode());
        }
        if (releves.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("profilsReleves", releves.size()).append("droitsReleves", droits))
                .append("sources", new Document("profils", releves))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} profil(s) relevé(s), {} droit(s)", ID, releves.size(), droits);
    }
}
