package com.example.Pointage_Cleanic.Enum.comptes;

/**
 * Type de compte (lot 1 / 1g, D9). Un compte INTERNE ou AGENT part d'une fiche du Personnel
 * ({@code employeId}) ; un compte EXTERNE (cabinet, auditeur) a une date de fin ; TECHNIQUE est
 * réservé aux comptes de service.
 */
public enum TypeCompte {
    INTERNE, AGENT, EXTERNE, TECHNIQUE
}
