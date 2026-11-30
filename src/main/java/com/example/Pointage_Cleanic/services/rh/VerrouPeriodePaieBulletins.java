package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.repositories.rh.BulletinPaieRepository;
import com.example.Pointage_Cleanic.services.parametres.VerrouPeriodePaie;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.List;

/**
 * Un mois de paie est verrouillé dès qu'un de ses bulletins est validé ({@code VALIDE}, ou
 * {@code PAYE} qui le suppose) : une évolution d'un paramètre de paie ne peut plus prendre effet
 * ce mois-là (CDC §5.4, §5.7 ; exception de la paie à D7, lot 1 / 1c).
 */
@Component
@RequiredArgsConstructor
public class VerrouPeriodePaieBulletins implements VerrouPeriodePaie {

    static final List<StatutBulletin> VALIDES = List.of(StatutBulletin.VALIDE, StatutBulletin.PAYE);

    private final BulletinPaieRepository bulletins;

    @Override
    public boolean estVerrouille(YearMonth mois) {
        return bulletins.existsByPeriodeMoisAndPeriodeAnneeAndStatutIn(mois.getMonthValue(), mois.getYear(), VALIDES);
    }
}
