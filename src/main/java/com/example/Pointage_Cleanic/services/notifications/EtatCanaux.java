package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Optional;

/** Outils communs aux consommateurs de canal (lot 1 / 1k) : notification visée, état du canal. */
@Component
@RequiredArgsConstructor
public class EtatCanaux {

    private static final int ERREUR_MAX = 300;

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    /** Notification visée par l'événement si c'est bien ce canal, sinon vide. */
    public Optional<Notification> pour(EvenementDomaine evt, CanalNotification canal) {
        if (!ProductionNotifications.AGREGAT.equals(evt.getAgregatType())
                || !canal.name().equals(String.valueOf(evt.getPayload().get(ProductionNotifications.CANAL)))) {
            return Optional.empty();
        }
        return Optional.ofNullable(mongoTemplate.findById(evt.getAgregatId(), Notification.class));
    }

    public void marquer(Notification n, CanalNotification canal, StatutCanal statut, String erreur) {
        String base = "canaux." + canal.name() + ".";
        Update u = new Update().set(base + "statut", statut).inc(base + "tentatives", 1);
        if (statut == StatutCanal.ENVOYE) {
            u.set(base + "envoyeLe", clock.instant()).unset(base + "erreur");
        } else if (erreur != null) {
            u.set(base + "erreur", erreur.length() <= ERREUR_MAX ? erreur : erreur.substring(0, ERREUR_MAX));
        }
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(n.getId())), u, Notification.class);
    }
}
