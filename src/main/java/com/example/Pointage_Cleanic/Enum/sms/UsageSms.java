package com.example.Pointage_Cleanic.Enum.sms;

/** Motif d'un SMS envoyé (lot 1 / 1k ; {@code ACTIVATION} viendra avec 1m). */
public enum UsageSms {
    /** Code du second facteur à la connexion. */
    DEUXIEME_FACTEUR,
    /** Code envoyé au nouveau numéro du second facteur, pour le vérifier. */
    VERIFICATION_TELEPHONE,
    /** Canal SMS d'une notification (D14). */
    NOTIFICATION
}
