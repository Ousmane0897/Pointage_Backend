package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.ParametrageValorisationDto;
import com.example.Pointage_Cleanic.Dto.stockv2.ParametrageValorisationPayload;
import com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Méthode de valorisation par défaut (Stock v2 7.6), héritée par les produits sans méthode
 * propre. Paramètre daté {@code stock.valorisation.methodeDefaut} depuis le lot 1 / 1c (D7) ;
 * l'ancien singleton {@code stockv2_parametrage_valorisation} est migré (ChangeUnit 0018).
 *
 * <p>Sans version saisie, la méthode est « non définie » ({@link #methodeDefaut} renvoie
 * {@code null}, alerte {@code METHODE_NON_DEFINIE}) et FIXE s'applique : comportement d'avant 1c.
 */
@Service
@RequiredArgsConstructor
public class ParametrageValorisationService {

    private final ParametreService parametres;

    /** Méthode par défaut en vigueur aujourd'hui, ou {@code null} si jamais réglée. */
    public MethodeValorisation methodeDefaut() {
        return methodeDefaut(parametres.aujourdhui());
    }

    /** Méthode par défaut en vigueur à {@code date}, ou {@code null} si aucune n'est réglée à cette date. */
    public MethodeValorisation methodeDefaut(LocalDate date) {
        Object v = parametres.valeurSaisieA(Stock.METHODE_VALORISATION, date);
        return v == null ? null : MethodeValorisation.valueOf(v.toString());
    }

    /** Paramétrage à {@code date} (aujourd'hui par défaut) : FIXE affiché si non réglé, comme avant 1c. */
    public ParametrageValorisationDto get(LocalDate date) {
        LocalDate jour = date != null ? date : parametres.aujourdhui();
        MethodeValorisation m = methodeDefaut(jour);
        return ParametrageValorisationDto.builder()
                .methodeDefaut(m != null ? m : MethodeValorisation.FIXE)
                .dateEffet(jour)
                .prochaineDateEffet(parametres.prochaineDateEffet(List.of(Stock.METHODE_VALORISATION), jour))
                .build();
    }

    /** Nouvelle version datée (aujourd'hui au plus tôt) avec motif ; super-admin seul (contrôleur). */
    public ParametrageValorisationDto update(ParametrageValorisationPayload payload) {
        if (payload == null || payload.getMethodeDefaut() == null) {
            throw new IllegalArgumentException("La méthode de valorisation par défaut est obligatoire");
        }
        LocalDate dateEffet = payload.getDateEffet() != null ? payload.getDateEffet() : parametres.aujourdhui();
        parametres.programmerLot(Map.of(Stock.METHODE_VALORISATION, payload.getMethodeDefaut().name()),
                dateEffet, payload.getMotif());
        return get(dateEffet);
    }
}
