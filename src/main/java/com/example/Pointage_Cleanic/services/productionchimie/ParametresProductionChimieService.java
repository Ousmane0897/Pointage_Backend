package com.example.Pointage_Cleanic.services.productionchimie;

import com.example.Pointage_Cleanic.Dto.productionchimie.ParametresProductionChimieDto;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.ProductionChimie;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Paramétrage du module Production Chimie, lu dans les <b>paramètres datés</b> depuis le lot 1 /
 * 1c (D7) : l'ancien singleton {@code production_chimie_parametres} est migré (ChangeUnit 0017)
 * puis archivé. Aujourd'hui : la tolérance du contrôle du total d'une formule (défaut ± 0,1 %).
 */
@Service
@RequiredArgsConstructor
public class ParametresProductionChimieService {

    private final ParametreService parametres;

    /** Tolérance (± %) en vigueur à {@code date}. */
    public double toleranceA(LocalDate date) {
        return parametres.decimalA(ProductionChimie.TOLERANCE_TOTAL_PCT, date);
    }

    /** Paramètres en vigueur à {@code date} (aujourd'hui par défaut), avec la prochaine date programmée. */
    public ParametresProductionChimieDto getParametres(LocalDate date) {
        LocalDate jour = date != null ? date : parametres.aujourdhui();
        return ParametresProductionChimieDto.builder()
                .toleranceTotalPct(toleranceA(jour))
                .dateEffet(jour)
                .prochaineDateEffet(parametres.prochaineDateEffet(List.of(ProductionChimie.TOLERANCE_TOTAL_PCT), jour))
                .build();
    }

    /** Nouvelle version datée (aujourd'hui au plus tôt) avec motif ; super-admin seul (contrôleur). */
    public ParametresProductionChimieDto programmer(ParametresProductionChimieDto dto) {
        LocalDate dateEffet = dto.getDateEffet() != null ? dto.getDateEffet() : parametres.aujourdhui();
        if (dto.getToleranceTotalPct() == null) {
            throw new IllegalArgumentException("La tolérance du contrôle du total est obligatoire.");
        }
        parametres.programmerLot(Map.of(ProductionChimie.TOLERANCE_TOTAL_PCT, dto.getToleranceTotalPct()),
                dateEffet, dto.getMotif());
        return getParametres(dateEffet);
    }
}
