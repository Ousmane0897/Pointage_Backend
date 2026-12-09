package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.droits.ProfilStandardLePlusProche;
import com.example.Pointage_Cleanic.security.droits.ProfilStandardLePlusProche.Proximite;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeSet;

/**
 * ChangeUnit 0028 (lot 1 / 1g, point d'arrêt 2 du 02/12) : <b>lecture seule</b>, n'écrit qu'un
 * rapport dans {@code migration_rapports}. Pour chaque profil {@code MIGRE-*} créé par la 0025 :
 * ses comptes, ses droits sensibles, le profil standard du CDC le plus proche
 * ({@link ProfilStandardLePlusProche}) et les écarts. Sert à la revue après la bascule, qui
 * remplacera les MIGRE-* par les profils standard (plusieurs reproduisent des accès trop larges).
 * Le prestataire renvoie ce rapport (annexe 1g de {@code basculement-v3.md}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RevueProfilsMigresMigration {

    public static final String ID = "0028-revue-profils-migres";

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        List<Document> lignes = lignes();
        if (lignes.isEmpty()) {
            return; // base sans compte migré (installation neuve) : rien à revoir
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("profilsMigres", lignes.size()))
                .append("sources", new Document("profils", lignes))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} profil(s) MIGRE à revoir", ID, lignes.size());
    }

    /** Une ligne par profil MIGRE-*, triée par code (aussi utilisée par les tests). */
    public List<Document> lignes() {
        List<Profil> standards = mongoTemplate.find(
                new Query(Criteria.where("origine").is(Profil.ORIGINE_DEPART)), Profil.class);
        List<Profil> migres = mongoTemplate.find(new Query(Criteria.where("origine").is(Profil.ORIGINE_MIGRATION)
                .and("code").regex("^MIGRE-")), Profil.class);
        migres.sort(java.util.Comparator.comparingInt(RevueProfilsMigresMigration::rang));
        List<Document> lignes = new ArrayList<>();
        for (Profil m : migres) {
            List<String> comptes = mongoTemplate.find(new Query(Criteria.where("profilIds").is(m.getId())), Compte.class)
                    .stream().map(Compte::email).sorted().toList();
            Document d = new Document("code", m.getCode())
                    .append("comptes", comptes)
                    .append("droitsSensibles", noms(m.getDroitsSensibles()));
            Proximite p = ProfilStandardLePlusProche.pour(m, standards);
            if (p != null) {
                d.append("profilStandardLePlusProche", p.code())
                        .append("distance", p.distance())
                        .append("sousRubriquesEnTrop", new Document(new LinkedHashMap<>(p.enTrop())))
                        .append("sousRubriquesEnMoins", new Document(new LinkedHashMap<>(p.enMoins())))
                        .append("sensiblesEnTrop", noms(p.sensiblesEnTrop()))
                        .append("sensiblesEnMoins", noms(p.sensiblesEnMoins()));
            }
            lignes.add(d);
        }
        return lignes;
    }

    private static List<String> noms(java.util.Set<? extends Enum<?>> s) {
        return s == null ? List.of() : new TreeSet<>(s.stream().map(Enum::name).toList()).stream().toList();
    }

    private static int rang(Profil p) {
        try {
            return Integer.parseInt(p.getCode().substring("MIGRE-".length()));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
