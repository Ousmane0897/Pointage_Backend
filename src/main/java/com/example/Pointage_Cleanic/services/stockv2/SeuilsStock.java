package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;

/**
 * Seuils du module Stock lus à date dans les paramètres (lot 1 / 1c, D7). Remplace les constantes
 * de {@code ValorisationSupport}, {@code TableauBordStockService} et {@code ApprovisionnementService}
 * (et leurs doublons du front). Une date nulle vaut aujourd'hui (heure de Dakar).
 */
@Component
@RequiredArgsConstructor
public class SeuilsStock {

    private final ParametreService parametres;
    private final Clock clock;

    public double seuilDerivePct(LocalDate date) {
        return parametres.decimalA(Stock.SEUIL_DERIVE_PCT, jour(date));
    }

    public double seuilDeriveCritiquePct(LocalDate date) {
        return parametres.decimalA(Stock.SEUIL_DERIVE_CRITIQUE_PCT, jour(date));
    }

    public double margeMiniPct(LocalDate date) {
        return parametres.decimalA(Stock.MARGE_MINI_PCT, jour(date));
    }

    public double ecartCoutAnormalPct(LocalDate date) {
        return parametres.decimalA(Stock.ECART_COUT_ANORMAL_PCT, jour(date));
    }

    public Period dormance(LocalDate date) {
        return parametres.dureeA(Stock.DORMANCE, jour(date));
    }

    public int nbMoisAppro(LocalDate date) {
        return (int) parametres.entierA(Stock.APPRO_NB_MOIS, jour(date));
    }

    public LocalDate aujourdhui() {
        return LocalDate.now(clock);
    }

    private LocalDate jour(LocalDate date) {
        return date != null ? date : aujourdhui();
    }
}
