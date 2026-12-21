package com.example.Pointage_Cleanic.config;

import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandStartedEvent;
import org.bson.BsonValue;
import org.springframework.boot.autoconfigure.mongo.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Écouteur des commandes envoyées par le driver MongoDB, monté sur <b>tous</b> les contextes de
 * test qui chargent l'application (configuration des sources de test, trouvée par le balayage de
 * {@code com.example.Pointage_Cleanic} : la clé du cache des contextes ne change pas).
 *
 * <p>Il ne dépend d'aucune horloge, contrairement au profileur du serveur (correctif du 18/12 :
 * la date de début lue au serveur ne suffisait pas, 0 lecture comptée au lieu de 3 dans une suite
 * complète). Le driver synchrone appelle l'écouteur dans le fil qui exécute la commande : un
 * abonné ne reçoit que les commandes de son fil (celui de la requête MockMvc ou de l'appel au
 * service), pas celles d'une tâche planifiée qui tournerait au même moment.
 */
@Configuration(proxyBeanMethods = false)
public class EcouteurCommandesMongo {

    /** Commandes de lecture comptées : celles que le profileur classait en {@code query} ou {@code command}. */
    public static final Set<String> LECTURES = Set.of("find", "aggregate", "count", "distinct");

    /** Lecture observée : base, collection et commande. */
    public record Lecture(String base, String collection, String commande) {
    }

    private static final CopyOnWriteArrayList<Abonne> ABONNES = new CopyOnWriteArrayList<>();

    private record Abonne(Thread fil, Consumer<Lecture> consommateur) {
    }

    @Bean
    MongoClientSettingsBuilderCustomizer ecouteurCommandesMongoDeTest() {
        return builder -> builder.addCommandListener(new CommandListener() {
            @Override
            public void commandStarted(CommandStartedEvent event) {
                if (ABONNES.isEmpty() || !LECTURES.contains(event.getCommandName())) {
                    return;
                }
                BsonValue cible = event.getCommand().get(event.getCommandName());
                if (cible == null || !cible.isString()) {
                    return;
                }
                Lecture lecture = new Lecture(event.getDatabaseName(), cible.asString().getValue(), event.getCommandName());
                Thread fil = Thread.currentThread();
                for (Abonne a : ABONNES) {
                    if (a.fil() == fil) {
                        a.consommateur().accept(lecture);
                    }
                }
            }
        });
    }

    /** Abonne le fil courant ; l'abonnement se clôt par le {@link AutoCloseable} rendu. */
    public static AutoCloseable abonner(Consumer<Lecture> consommateur) {
        Abonne abonne = new Abonne(Thread.currentThread(), consommateur);
        ABONNES.add(abonne);
        return () -> ABONNES.remove(abonne);
    }
}
