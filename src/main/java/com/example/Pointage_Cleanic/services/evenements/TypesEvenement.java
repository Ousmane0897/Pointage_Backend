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

    /** Alertes Terrain (lot 1 / 1k) : payload {@code destinataireId}, {@code niveau}, {@code titre}, {@code message}. */
    public static final String ALERTE_TERRAIN_OUVERTE = "ALERTE_TERRAIN_OUVERTE";
    public static final String ALERTE_TERRAIN_ESCALADEE = "ALERTE_TERRAIN_ESCALADEE";
    public static final String ALERTE_TERRAIN_RESOLUE = "ALERTE_TERRAIN_RESOLUE";

    /**
     * Une notification à servir sur un canal (lot 1 / 1k, D14) : un événement par notification et par
     * canal, donc un nouvel essai propre à chacun. Payload {@code canal}.
     */
    public static final String NOTIFICATION_CREEE = "NOTIFICATION_CREEE";

    private TypesEvenement() {
    }
}
