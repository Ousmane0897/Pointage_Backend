package com.example.Pointage_Cleanic.services.sms;

/** Résultat d'un envoi de SMS (lot 1 / 1k). {@code erreur} ne contient jamais le texte du message. */
public record ResultatEnvoi(boolean envoye, String referenceFournisseur, String erreur) {

    public static ResultatEnvoi reussi(String referenceFournisseur) {
        return new ResultatEnvoi(true, referenceFournisseur, null);
    }

    public static ResultatEnvoi echec(String erreur) {
        return new ResultatEnvoi(false, null, erreur);
    }
}
