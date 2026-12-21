package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.config.EcouteurCommandesMongo;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Compte les lectures ({@code find}, {@code aggregate}, {@code count}, {@code distinct}) envoyées à
 * une collection par le fil courant, entre {@link #demarrer} et {@link #close}. Sert à vérifier
 * qu'une liste est résolue « en lot ».
 *
 * <p>Mesure prise côté driver ({@link EcouteurCommandesMongo}), sans horloge : remplace le
 * profileur du serveur (niveau 2, filtre {@code ts ≥ début}), qui perdait des lectures quand les
 * horloges divergeaient (échecs « 0 au lieu de 3 » en suite complète, 18/12). Les {@code getMore}
 * ne sont pas comptés, comme avant.
 */
final class CompteurRequetesMongo implements AutoCloseable {

    private final AtomicLong lectures = new AtomicLong();
    private final AutoCloseable abonnement;

    private CompteurRequetesMongo(MongoTemplate mongoTemplate, String collection) {
        String base = mongoTemplate.getDb().getName();
        this.abonnement = EcouteurCommandesMongo.abonner(l -> {
            if (l.base().equals(base) && l.collection().equals(collection)) {
                lectures.incrementAndGet();
            }
        });
    }

    static CompteurRequetesMongo demarrer(MongoTemplate mongoTemplate, String collection) {
        return new CompteurRequetesMongo(mongoTemplate, collection);
    }

    /** Lectures reçues par la collection depuis le démarrage. */
    long lectures() {
        return lectures.get();
    }

    @Override
    public void close() throws Exception {
        abonnement.close();
    }
}
