package com.example.Pointage_Cleanic.services.evenements;

/** Types d'événements de domaine publiés (lot 1 / 1b, décision D5). */
public final class TypesEvenement {

    public static final String PIECE_CREEE = "PIECE_CREEE";
    public static final String PIECE_MODIFIEE = "PIECE_MODIFIEE";
    public static final String PIECE_SOUMISE = "PIECE_SOUMISE";
    public static final String PIECE_VALIDEE = "PIECE_VALIDEE";
    public static final String PIECE_REFUSEE = "PIECE_REFUSEE";
    public static final String PIECE_REPRISE = "PIECE_REPRISE";
    public static final String PIECE_ANNULEE = "PIECE_ANNULEE";
    public static final String PIECE_ABANDONNEE = "PIECE_ABANDONNEE";

    /** Sortie d'un employé (statut SORTI, lot 1 / 1g, F010) : payload {@code employeId}, {@code dateSortie}. */
    public static final String EMPLOYE_SORTI = "EMPLOYE_SORTI";

    private TypesEvenement() {
    }
}
