package com.example.Pointage_Cleanic.Dto.comptes;

/** Corps des routes du numéro du second facteur (lot 1 / 1k). */
public final class TelephoneSecuriteRequests {

    private TelephoneSecuriteRequests() {
    }

    /** Le titulaire change son numéro : mot de passe exigé. */
    public record ChangementTitulaire(String motDePasse, String telephone) {
    }

    /** Code reçu au nouveau numéro. */
    public record Verification(String defi, String code) {
    }

    /** Un compte DIRECTION change le numéro d'un autre compte ; {@code telephone} vide = retrait. */
    public record ChangementDirection(String telephone, String motif) {
    }

    /** Réponse 202 : un code est parti au nouveau numéro. */
    public record EtapeVerification(boolean verificationRequise, String defi, String telephoneMasque,
                                    long expireDansSecondes) {
    }
}
