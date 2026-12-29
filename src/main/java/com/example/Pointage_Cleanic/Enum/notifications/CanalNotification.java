package com.example.Pointage_Cleanic.Enum.notifications;

/** Canaux d'une notification (lot 1 / 1k, D14). */
public enum CanalNotification {
    /** Cloche de l'application, poussée STOMP sur {@code /user/queue/notifications}. */
    APP,
    EMAIL,
    SMS
}
