package com.example.Pointage_Cleanic.Enum.notifications;

/** État d'un canal d'une notification (lot 1 / 1k, D14). */
public enum StatutCanal {
    /** Événement publié, envoi pas encore fait. */
    A_ENVOYER,
    ENVOYE,
    /** Dernier essai en échec ; l'outbox réessaie (1 min → 1 h, puis {@code EN_ERREUR}). */
    ECHEC,
    /** Aucun fournisseur (SMS {@code aucun}) : pas de nouvel essai. */
    NON_DISPONIBLE,
    /** Le destinataire n'a ni e-mail (canal EMAIL) ni numéro (canal SMS) : pas de nouvel essai. */
    SANS_ADRESSE
}
