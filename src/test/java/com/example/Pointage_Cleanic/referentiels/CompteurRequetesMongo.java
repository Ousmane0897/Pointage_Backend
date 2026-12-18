package com.example.Pointage_Cleanic.referentiels;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.util.Date;

/**
 * Compte les requêtes reçues par une collection, avec le profileur de MongoDB (niveau 2) : sans
 * contexte Spring dédié. Les tests sont exécutés un par un ({@code maxParallelForks = 1}) : seules
 * les requêtes du test en cours sont comptées. Sert à vérifier qu'une liste est résolue « en lot ».
 *
 * <p>Le début du comptage est lu à l'<b>horloge du serveur</b> ({@code hello.localTime}), comme les
 * horodatages {@code ts} du profileur : l'horloge du poste et celle du conteneur Docker peuvent
 * s'écarter de quelques dizaines de millisecondes, assez pour exclure toutes les lectures d'une
 * requête rapide (correctif du 18/12 : 0 lecture comptée au lieu de 3 dans une suite complète).
 */
final class CompteurRequetesMongo implements AutoCloseable {

    private final MongoTemplate mongoTemplate;
    private final String collection;
    private final Date debut;

    private CompteurRequetesMongo(MongoTemplate mongoTemplate, String collection) {
        this.mongoTemplate = mongoTemplate;
        this.collection = collection;
        mongoTemplate.getDb().runCommand(new Document("profile", 0));
        mongoTemplate.getDb().getCollection("system.profile").drop();
        this.debut = mongoTemplate.getDb().runCommand(new Document("hello", 1)).getDate("localTime");
        mongoTemplate.getDb().runCommand(new Document("profile", 2));
    }

    static CompteurRequetesMongo demarrer(MongoTemplate mongoTemplate, String collection) {
        return new CompteurRequetesMongo(mongoTemplate, collection);
    }

    /** Lectures ({@code find}, {@code aggregate}) reçues par la collection depuis le démarrage. */
    long lectures() {
        String ns = mongoTemplate.getDb().getName() + "." + collection;
        return mongoTemplate.getDb().getCollection("system.profile").countDocuments(new Document("ns", ns)
                .append("op", new Document("$in", java.util.List.of("query", "command")))
                .append("command.getMore", new Document("$exists", false))
                .append("ts", new Document("$gte", debut)));
    }

    @Override
    public void close() {
        mongoTemplate.getDb().runCommand(new Document("profile", 0));
    }
}
