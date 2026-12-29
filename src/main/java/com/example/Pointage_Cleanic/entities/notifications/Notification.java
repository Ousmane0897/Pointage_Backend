package com.example.Pointage_Cleanic.entities.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/**
 * Notification persistée (lot 1 / 1k, D14), adressée à <b>un compte</b>. Produite uniquement par un
 * consommateur d'événements ({@code ProductionNotifications}), dans sa transaction ; chaque canal est
 * servi par son propre événement {@code NOTIFICATION_CREEE}, donc par son propre nouvel essai.
 * Jamais supprimée par l'application (conservation : D15, plus tard).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = Notification.COLLECTION)
public class Notification {

    public static final String COLLECTION = "notifications";

    @Id
    private String id;

    private String destinataireCompteId;
    /** Code du catalogue ({@code TypesNotification}). */
    private String type;
    private String titre;
    private String message;
    /** Chemin du front à ouvrir (relatif, ex. {@code /admin/...}), ou {@code null}. */
    private String lien;
    /** Objet concerné : type ({@code BE}, {@code ALERTE_TERRAIN}…) et identifiant. */
    private Objet objet;

    @Builder.Default
    private Map<CanalNotification, EtatCanal> canaux = new EnumMap<>(CanalNotification.class);

    /** Contenu du canal EMAIL quand il diffère du titre et du message (mail de création d'un bon). */
    private Courriel courriel;

    private boolean lue;
    private Instant lueLe;
    private Instant creeLe;
    /** Événement de domaine qui l'a produite. */
    private String evenementId;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Objet {
        private String type;
        private String id;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EtatCanal {
        private StatutCanal statut;
        private int tentatives;
        private Instant envoyeLe;
        private String erreur;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Courriel {
        private String sujet;
        private String corpsHtml;
    }
}
