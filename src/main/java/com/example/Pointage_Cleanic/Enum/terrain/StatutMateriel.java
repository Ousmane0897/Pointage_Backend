package com.example.Pointage_Cleanic.Enum.terrain;

/**
 * Statut d'une unité du parc. {@code REFORME} (lot 1 / 1e, ajustement du 15/12) : unité retirée du
 * parc par {@code /desactiver}, distincte de {@code HORS_SERVICE} (en panne) ; exclue de la liste
 * par défaut, des alertes de maintenance et des opérations courantes.
 */
public enum StatutMateriel {
    EN_SERVICE, EN_MAINTENANCE, EN_PANNE, HORS_SERVICE, EN_TRANSIT, REFORME
}