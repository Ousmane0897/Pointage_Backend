package com.example.Pointage_Cleanic.migrations;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.HashSet;
import java.util.Set;

/**
 * Identifiants des fiches du Personnel, lus une fois (1d-2, migrations 0035 à 0038) : sert à décider
 * si une référence désigne une fiche, sans jamais rattacher par le nom.
 */
final class ReferencesFiches {

    static final String DOSSIERS = "dossiers_employes";

    private ReferencesFiches() {
    }

    /** Ids (sous forme de texte) de tous les documents d'une collection. */
    static Set<String> ids(MongoTemplate mongoTemplate, String collection) {
        Query q = new Query();
        q.fields().include("_id");
        Set<String> ids = new HashSet<>();
        mongoTemplate.find(q, Document.class, collection).forEach(d -> ids.add(String.valueOf(d.get("_id"))));
        return ids;
    }

    static Set<String> fiches(MongoTemplate mongoTemplate) {
        return ids(mongoTemplate, DOSSIERS);
    }

    static boolean renseigne(String valeur) {
        return valeur != null && !valeur.isBlank();
    }
}
