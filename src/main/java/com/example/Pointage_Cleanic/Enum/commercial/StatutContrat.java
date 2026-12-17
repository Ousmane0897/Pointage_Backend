package com.example.Pointage_Cleanic.Enum.commercial;

import com.example.Pointage_Cleanic.Enum.pieces.StatutPiece;

/**
 * Statut d'un contrat client (lot 1 / 1f, D8, écart 1) : {@code BROUILLON → EN_COURS} (validation,
 * numéro {@code CTR-…}) {@code → TERMINE} ou {@code ANNULE} ; un brouillon s'{@code ABANDONNE}.
 * Avenants et circuit de validation : lots 5 et 1h.
 */
public enum StatutContrat {
    BROUILLON,
    EN_COURS,
    TERMINE,
    ANNULE,
    ABANDONNE;

    public StatutPiece statutPiece() {
        return switch (this) {
            case BROUILLON -> StatutPiece.BROUILLON;
            case EN_COURS, TERMINE -> StatutPiece.VALIDEE;
            case ANNULE -> StatutPiece.ANNULEE;
            case ABANDONNE -> StatutPiece.ABANDONNEE;
        };
    }
}
