package com.example.Pointage_Cleanic.Enum.rapprochements;

/** Ce qu'un cas en attente demande de rapprocher (lot 1 / 1d). */
public enum NatureRapprochement {
    /** Compte sans fiche du Personnel (rapport 0025, migration 0034) : écran Paramètres et accès. */
    COMPTE,
    /** Fiche legacy ({@code employes_complet}, {@code employes}) sans lien sûr (migration 0032). */
    FICHE_LEGACY,
    /** Deux fiches du Personnel qui semblent désigner la même personne (migration 0031). */
    DOUBLON_FICHE,
    /** Libellé de site d'une affectation RH sans site unique (migration 0030). */
    SITE_LIBELLE
}
