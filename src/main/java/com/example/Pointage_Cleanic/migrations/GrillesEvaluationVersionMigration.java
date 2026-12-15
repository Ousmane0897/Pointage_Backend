package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Grilles d'évaluation RH sous verrou optimiste (correctifs e2e 1d-2), ChangeUnit 0048, rejouable :
 * {@code version: 0} posé sur les grilles qui n'en ont pas. Sans lui, Spring Data prendrait une grille
 * existante pour une nouvelle (version nulle) et son premier enregistrement échouerait en doublon.
 * Ajout pur : aucune valeur effacée, retour arrière inutile.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GrillesEvaluationVersionMigration {

    public static final String ID = "0048-grilles-evaluation-version";
    public static final String COLLECTION = "grilles_evaluation";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        long versionnees = mongoTemplate.updateMulti(new Query(Criteria.where("version").exists(false)),
                new Update().set("version", 0L), COLLECTION).getModifiedCount();
        if (versionnees == 0) {
            return;
        }
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        c.ajouter("grillesVersionnees", (int) versionnees);
        rapport.ecrire(ID, c);
        log.info("{} : {} grille(s) versionnée(s)", ID, versionnees);
    }
}
