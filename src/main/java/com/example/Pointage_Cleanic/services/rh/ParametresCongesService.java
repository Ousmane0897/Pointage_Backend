package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rh.PalierAncienneteCongeDto;
import com.example.Pointage_Cleanic.Dto.rh.ParametresCongesDto;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Conges;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Barème des droits à congés, lu dans les <b>paramètres datés</b> depuis le lot 1 / 1c (D7) :
 * l'ancien singleton {@code parametres_conges}, écrasé sans date d'effet, est migré (ChangeUnit
 * 0015) puis archivé, et la propriété {@code app.conges.jours-acquis-par-mois} avec lui.
 *
 * <ul>
 *   <li>lecture : {@link #baremeA(LocalDate)} ; pour un solde, {@link #baremesPourCalcul} donne le
 *       barème de chaque exercice (celui en vigueur au 31/12, ou aujourd'hui pour l'exercice en
 *       cours) ;</li>
 *   <li>saisie : une nouvelle version datée (aujourd'hui au plus tôt) des seuls champs renseignés,
 *       avec un motif, réservée au super-admin par le contrôleur ({@code parametres.seuils} en 1g).</li>
 * </ul>
 * Le plafond de la majoration enfants « sans plafond » est stocké {@value #SANS_PLAFOND}.
 */
@Service
@RequiredArgsConstructor
public class ParametresCongesService {

    /** Valeur stockée pour « aucun plafond » de la majoration enfants. */
    public static final long SANS_PLAFOND = -1L;

    public static final List<String> CLES = List.of(Conges.JOURS_ACQUIS_PAR_MOIS, Conges.SUPPLEMENT_ENFANTS_ACTIF,
            Conges.JOURS_PAR_ENFANT, Conges.AGE_MAX_ENFANT, Conges.RESERVER_AUX_MERES, Conges.PLAFOND_JOURS_ENFANTS,
            Conges.SUPPLEMENT_ANCIENNETE_ACTIF, Conges.PALIERS_ANCIENNETE, Conges.PRORATISER_SUPPLEMENTS);

    private final ParametreService parametres;

    /** Barème en vigueur à {@code date} (aujourd'hui par défaut), avec la prochaine date programmée. */
    public ParametresCongesDto getParametres(LocalDate date) {
        LocalDate jour = date != null ? date : parametres.aujourdhui();
        ParametresCongesDto dto = toDto(baremeA(jour));
        dto.setDateEffet(jour);
        dto.setProchaineDateEffet(parametres.prochaineDateEffet(CLES, jour));
        return dto;
    }

    public ParametresCongesDto getParametres() {
        return getParametres(null);
    }

    /**
     * Nouvelle version des champs renseignés (les autres ne changent pas), à {@code dateEffet}
     * (aujourd'hui par défaut), avec un motif. Tout ou rien.
     */
    public ParametresCongesDto programmer(ParametresCongesDto dto) {
        Map<String, Object> valeurs = new LinkedHashMap<>();
        mettre(valeurs, Conges.JOURS_ACQUIS_PAR_MOIS, dto.getJoursAcquisParMois());
        mettre(valeurs, Conges.SUPPLEMENT_ENFANTS_ACTIF, dto.getSupplementEnfantsActif());
        mettre(valeurs, Conges.JOURS_PAR_ENFANT, dto.getJoursParEnfant());
        mettre(valeurs, Conges.AGE_MAX_ENFANT, dto.getAgeMaxEnfant());
        mettre(valeurs, Conges.RESERVER_AUX_MERES, dto.getReserverAuxMeres());
        mettre(valeurs, Conges.SUPPLEMENT_ANCIENNETE_ACTIF, dto.getSupplementAncienneteActif());
        mettre(valeurs, Conges.PRORATISER_SUPPLEMENTS, dto.getProratiserSupplements());
        if (dto.getPlafondJoursEnfants() != null) {
            // Un plafond négatif retire le plafond (sentinelle historique de ce PUT).
            valeurs.put(Conges.PLAFOND_JOURS_ENFANTS,
                    dto.getPlafondJoursEnfants() < 0 ? SANS_PLAFOND : dto.getPlafondJoursEnfants().longValue());
        }
        if (dto.getPaliersAnciennete() != null) {
            valeurs.put(Conges.PALIERS_ANCIENNETE, paliersEnValeur(dto.getPaliersAnciennete()));
        }
        LocalDate dateEffet = dto.getDateEffet() != null ? dto.getDateEffet() : parametres.aujourdhui();
        parametres.programmerLot(valeurs, dateEffet, dto.getMotif());
        return getParametres(dateEffet);
    }

    /** Barèmes exercice par exercice pour un calcul de solde à la date {@code aujourdhui}. */
    public BaremesParExercice baremesPourCalcul(LocalDate aujourdhui) {
        return new BaremesParExercice(aujourdhui, this::baremeA);
    }

    /** Snapshot immuable du barème en vigueur à {@code date}. */
    public BaremeConges baremeA(LocalDate date) {
        long plafond = parametres.entierA(Conges.PLAFOND_JOURS_ENFANTS, date);
        List<BaremeConges.Palier> paliers = parametres.listeA(Conges.PALIERS_ANCIENNETE, date, PalierAncienneteCongeDto.class)
                .stream()
                .map(p -> new BaremeConges.Palier(p.getAnneesAnciennete(), p.getJoursSupplementaires()))
                .sorted(Comparator.comparingInt(BaremeConges.Palier::anneesAnciennete))
                .toList();
        return new BaremeConges(
                (int) parametres.entierA(Conges.JOURS_ACQUIS_PAR_MOIS, date),
                parametres.booleenA(Conges.SUPPLEMENT_ENFANTS_ACTIF, date),
                (int) parametres.entierA(Conges.JOURS_PAR_ENFANT, date),
                (int) parametres.entierA(Conges.AGE_MAX_ENFANT, date),
                parametres.booleenA(Conges.RESERVER_AUX_MERES, date),
                plafond < 0 ? null : (int) plafond,
                parametres.booleenA(Conges.SUPPLEMENT_ANCIENNETE_ACTIF, date),
                paliers,
                parametres.booleenA(Conges.PRORATISER_SUPPLEMENTS, date));
    }

    /** Paliers {@code {anneesAnciennete, joursSupplementaires}} triés, pour une valeur de paramètre. */
    public static List<Map<String, Object>> paliersEnValeur(List<PalierAncienneteCongeDto> paliers) {
        return paliers.stream()
                .sorted(Comparator.comparing(PalierAncienneteCongeDto::getAnneesAnciennete,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(p -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("anneesAnciennete", p.getAnneesAnciennete());
                    m.put("joursSupplementaires", p.getJoursSupplementaires());
                    return m;
                })
                .toList();
    }

    private static void mettre(Map<String, Object> valeurs, String cle, Object valeur) {
        if (valeur != null) {
            valeurs.put(cle, valeur);
        }
    }

    private static ParametresCongesDto toDto(BaremeConges b) {
        return ParametresCongesDto.builder()
                .joursAcquisParMois(b.joursAcquisParMois())
                .supplementEnfantsActif(b.supplementEnfantsActif())
                .joursParEnfant(b.joursParEnfant())
                .ageMaxEnfant(b.ageMaxEnfant())
                .reserverAuxMeres(b.reserverAuxMeres())
                .plafondJoursEnfants(b.plafondJoursEnfants())
                .supplementAncienneteActif(b.supplementAncienneteActif())
                .paliersAnciennete(b.paliersAnciennete().stream()
                        .map(p -> PalierAncienneteCongeDto.builder()
                                .anneesAnciennete(p.anneesAnciennete())
                                .joursSupplementaires(p.joursSupplementaires())
                                .build())
                        .toList())
                .proratiserSupplements(b.proratiserSupplements())
                .build();
    }
}
