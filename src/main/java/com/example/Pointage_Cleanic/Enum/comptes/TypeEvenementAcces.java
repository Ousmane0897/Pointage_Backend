package com.example.Pointage_Cleanic.Enum.comptes;

/** Événements du journal des accès (lot 1 / 1g, D6, CDC §13.1 « Journal des accès »). */
public enum TypeEvenementAcces {
    CONNEXION_REUSSIE,
    CONNEXION_ECHOUEE,
    CONNEXION_COMPTE_VERROUILLE,
    CONNEXION_COMPTE_DESACTIVE,
    VERROUILLAGE,
    RAFRAICHISSEMENT_REFUSE,
    REUTILISATION_JETON,
    DECONNEXION,
    ACCES_REFUSE,
    CREATION_COMPTE,
    MODIFICATION_DROITS,
    DESACTIVATION_COMPTE,
    REACTIVATION_COMPTE,
    DESACTIVATION_PROGRAMMEE,
    REINITIALISATION_MOT_DE_PASSE,
    MODIFICATION_PROFIL,
    CREATION_PROFIL,
    EXPORT,
    /** Compte sans fiche tranché à l'écran de rapprochement (lot 1 / 1d) : lié, externe ou technique. */
    RAPPROCHEMENT_COMPTE,
    /** Consultation d'un fichier sensible (lot 1 / 1i, D6) : justificatif, document RH, contrat, pièce de sanction. */
    CONSULTATION_FICHIER
}
