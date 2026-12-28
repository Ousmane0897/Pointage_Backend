package com.example.Pointage_Cleanic.Enum.comptes;

/** Usage d'un code à usage unique (lot 1 / 1g, modèle posé ; envoi par SMS en 1k et 1m). */
public enum UsageCode {
    ACTIVATION, DEUXIEME_FACTEUR, DEFI,
    /** Vérification du nouveau numéro du second facteur (lot 1 / 1k). */
    VERIFICATION_TELEPHONE
}
