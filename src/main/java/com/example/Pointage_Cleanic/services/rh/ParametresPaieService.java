package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rh.ParametresPaieDto;
import com.example.Pointage_Cleanic.Mapper.rh.ParametresPaieMapper;
import com.example.Pointage_Cleanic.entities.rh.ParametresPaie;
import com.example.Pointage_Cleanic.entities.rh.TrancheIr;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Paie;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Paramètres de paie (taux IPRES, CSS, AT/MP, TRIMF, barème IR…), lus dans les <b>paramètres
 * datés</b> depuis le lot 1 / 1c (D7) : l'ancien singleton {@code parametres_paie}, écrasé sans
 * date d'effet, est migré (ChangeUnit 0014) puis archivé.
 *
 * <p>Un bulletin lit les valeurs en vigueur <b>sur sa période</b> (le 1er du mois de paie, CDC
 * §5.7) : le bulletin de mars recalculé en avril garde les taux de mars. Une évolution prend effet
 * le 1er d'un mois ; le mois en cours seulement si aucun bulletin du mois n'est validé
 * ({@link VerrouPeriodePaieBulletins}).
 *
 * <p>{@link ParametresPaie} reste l'objet de calcul passé à {@link CalculPaieService} ; il n'est
 * plus persisté.
 */
@Service
@RequiredArgsConstructor
public class ParametresPaieService {

    private final ParametreService parametres;
    private final ParametresPaieMapper mapper;

    /** Valeurs en vigueur sur la période d'un bulletin (le 1er du mois). */
    public ParametresPaie pourPeriode(YearMonth mois) {
        return aDate(mois.atDay(1));
    }

    public ParametresPaie aDate(LocalDate date) {
        return ParametresPaie.builder()
                .tauxIpresGeneralSalarie(parametres.decimalA(Paie.TAUX_IPRES_GENERAL_SALARIE, date))
                .tauxIpresGeneralEmployeur(parametres.decimalA(Paie.TAUX_IPRES_GENERAL_EMPLOYEUR, date))
                .plafondIpresGeneral(parametres.entierA(Paie.PLAFOND_IPRES_GENERAL, date))
                .tauxIpresComplementaireSalarie(parametres.decimalA(Paie.TAUX_IPRES_COMPLEMENTAIRE_SALARIE, date))
                .tauxIpresComplementaireEmployeur(parametres.decimalA(Paie.TAUX_IPRES_COMPLEMENTAIRE_EMPLOYEUR, date))
                .plafondIpresComplementaire(parametres.entierA(Paie.PLAFOND_IPRES_COMPLEMENTAIRE, date))
                .tauxCssPrestationsFamilialesEmployeur(parametres.decimalA(Paie.TAUX_CSS_PF_EMPLOYEUR, date))
                .plafondCss(parametres.entierA(Paie.PLAFOND_CSS, date))
                .tauxAtMpDefaut(parametres.decimalA(Paie.TAUX_AT_MP_DEFAUT, date))
                .montantTrimfMensuel(parametres.entierA(Paie.MONTANT_TRIMF_MENSUEL, date))
                .joursOuvrablesStandardMois((int) parametres.entierA(Paie.JOURS_OUVRABLES_STANDARD, date))
                .baremeIr(parametres.listeA(Paie.BAREME_IR, date, TrancheIr.class))
                .build();
    }

    /** Valeurs en vigueur à {@code date} (aujourd'hui par défaut). */
    public ParametresPaieDto get(LocalDate date) {
        return mapper.toDto(aDate(date != null ? date : parametres.aujourdhui()));
    }

    /**
     * Programme, à une même date d'effet (1er d'un mois) et pour un même motif, une nouvelle version
     * de chaque valeur renseignée dans {@code valeurs} ; les champs nuls ne changent pas. Tout ou rien.
     */
    public ParametresPaieDto programmer(ParametresPaieDto valeurs, LocalDate dateEffet, String motif) {
        Map<String, Object> parCle = new LinkedHashMap<>();
        ajouter(parCle, Paie.TAUX_IPRES_GENERAL_SALARIE, valeurs, ParametresPaieDto::getTauxIpresGeneralSalarie);
        ajouter(parCle, Paie.TAUX_IPRES_GENERAL_EMPLOYEUR, valeurs, ParametresPaieDto::getTauxIpresGeneralEmployeur);
        ajouter(parCle, Paie.PLAFOND_IPRES_GENERAL, valeurs, ParametresPaieDto::getPlafondIpresGeneral);
        ajouter(parCle, Paie.TAUX_IPRES_COMPLEMENTAIRE_SALARIE, valeurs, ParametresPaieDto::getTauxIpresComplementaireSalarie);
        ajouter(parCle, Paie.TAUX_IPRES_COMPLEMENTAIRE_EMPLOYEUR, valeurs, ParametresPaieDto::getTauxIpresComplementaireEmployeur);
        ajouter(parCle, Paie.PLAFOND_IPRES_COMPLEMENTAIRE, valeurs, ParametresPaieDto::getPlafondIpresComplementaire);
        ajouter(parCle, Paie.TAUX_CSS_PF_EMPLOYEUR, valeurs, ParametresPaieDto::getTauxCssPrestationsFamilialesEmployeur);
        ajouter(parCle, Paie.PLAFOND_CSS, valeurs, ParametresPaieDto::getPlafondCss);
        ajouter(parCle, Paie.TAUX_AT_MP_DEFAUT, valeurs, ParametresPaieDto::getTauxAtMpDefaut);
        ajouter(parCle, Paie.MONTANT_TRIMF_MENSUEL, valeurs, ParametresPaieDto::getMontantTrimfMensuel);
        ajouter(parCle, Paie.JOURS_OUVRABLES_STANDARD, valeurs, ParametresPaieDto::getJoursOuvrablesStandardMois);
        if (valeurs != null && valeurs.getBaremeIr() != null) {
            parCle.put(Paie.BAREME_IR, valeurs.getBaremeIr().stream().map(ParametresPaieService::tranche).toList());
        }
        parametres.programmerLot(parCle, dateEffet, motif);
        return get(dateEffet);
    }

    private static void ajouter(Map<String, Object> parCle, String cle, ParametresPaieDto dto,
                                Function<ParametresPaieDto, Object> lecture) {
        Object v = dto == null ? null : lecture.apply(dto);
        if (v != null) {
            parCle.put(cle, v);
        }
    }

    private static Map<String, Object> tranche(TrancheIr t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("borneMin", t.getBorneMin());
        m.put("borneMax", t.getBorneMax());
        m.put("taux", t.getTaux());
        return m;
    }

    /** Pour la migration 0014 : un barème en liste d'objets {@code {borneMin, borneMax, taux}}. */
    public static List<Map<String, Object>> baremeEnValeur(List<TrancheIr> bareme) {
        return bareme.stream().map(ParametresPaieService::tranche).toList();
    }
}
