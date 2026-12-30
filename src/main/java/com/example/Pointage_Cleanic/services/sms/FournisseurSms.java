package com.example.Pointage_Cleanic.services.sms;

/**
 * Passerelle d'envoi des SMS (lot 1 / 1k, D11).
 *
 * <p>Une seule implémentation est active, choisie par {@code sms.fournisseur} :
 * <ul>
 *   <li>{@code factice} (défaut hors prod) : {@link FournisseurSmsFactice}, n'envoie rien et garde
 *       les messages en mémoire (développement, tests, e2e). <b>Refusé en prod</b>, sans dérogation
 *       (décision du 28/12, {@code SecretsRequisVerificateur}) ;</li>
 *   <li>{@code aucun} (défaut en prod) : {@link FournisseurSmsAucun}, indisponible. La double
 *       authentification et tout ce qui exige un SMS restent désactivés ;</li>
 *   <li>le fournisseur réel (Q3, choisi plus tard par la Direction) viendra dans une classe à part,
 *       avec ses identifiants en variables d'environnement contrôlées par
 *       {@code SecretsRequisVerificateur.SECRETS_PAR_FOURNISSEUR}.</li>
 * </ul>
 *
 * <p>Une implémentation ne journalise jamais le texte d'un message : il peut porter un code.
 */
public interface FournisseurSms {

    /** Nom stable du fournisseur (valeur de {@code sms.fournisseur}). */
    String nom();

    /** Faux si aucun envoi n'est possible (fournisseur {@code aucun}). */
    boolean disponible();

    /**
     * Envoie un SMS. Ne lève pas d'exception pour un refus du fournisseur : le résultat le dit.
     *
     * @param numeroE164 numéro normalisé ({@code +221…})
     * @param message    texte, jamais journalisé
     * @param reference  référence interne (identifiant de l'envoi), transmise au fournisseur
     */
    ResultatEnvoi envoyer(String numeroE164, String message, String reference);
}
