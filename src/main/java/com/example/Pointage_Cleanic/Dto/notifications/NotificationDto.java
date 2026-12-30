package com.example.Pointage_Cleanic.Dto.notifications;

import com.example.Pointage_Cleanic.entities.notifications.Notification;

import java.time.Instant;

/** Notification vue par son destinataire (cloche, {@code /user/queue/notifications}) : jamais l'état des canaux. */
public record NotificationDto(String id, String type, String titre, String message, String lien,
                              String objetType, String objetId, boolean lue, Instant lueLe, Instant creeLe) {

    public static NotificationDto de(Notification n) {
        return new NotificationDto(n.getId(), n.getType(), n.getTitre(), n.getMessage(), n.getLien(),
                n.getObjet() == null ? null : n.getObjet().getType(),
                n.getObjet() == null ? null : n.getObjet().getId(),
                n.isLue(), n.getLueLe(), n.getCreeLe());
    }
}
