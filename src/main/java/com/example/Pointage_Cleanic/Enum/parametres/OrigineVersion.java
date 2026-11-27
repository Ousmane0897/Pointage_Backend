package com.example.Pointage_Cleanic.Enum.parametres;

/**
 * D'où vient une version de paramètre (lot 1 / 1c).
 * <ul>
 *   <li>{@code SAISIE} : écrite par l'API (date d'effet jamais passée) ;</li>
 *   <li>{@code MIGRATION} : écrite par une ChangeUnit (reprise de l'existant, éventuellement
 *       rétroactive) ;</li>
 *   <li>{@code PROPOSITION_CDC} : valeur de départ du CDC §13.4 qui diffère de l'existant,
 *       écrite par migration en version future, « proposée, à confirmer » par la Direction.</li>
 * </ul>
 */
public enum OrigineVersion {
    SAISIE,
    MIGRATION,
    PROPOSITION_CDC
}
