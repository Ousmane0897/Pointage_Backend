package com.example.Pointage_Cleanic.services.parametres;

import java.time.YearMonth;

/**
 * Indique si un mois de paie est verrouillé, c'est-à-dire si au moins un bulletin de ce mois est
 * validé (lot 1 / 1c, exception de la paie à D7, CDC §5.4 et §5.7).
 *
 * <p>Une version de paramètre de paie peut prendre effet au 1er du <b>mois en cours</b> tant que
 * ce mois n'est pas verrouillé. Implémenté côté RH ; sans implémentation, le mois en cours est
 * considéré verrouillé (seuls les mois futurs sont permis).
 */
public interface VerrouPeriodePaie {

    boolean estVerrouille(YearMonth mois);
}
