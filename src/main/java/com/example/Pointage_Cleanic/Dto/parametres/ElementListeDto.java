package com.example.Pointage_Cleanic.Dto.parametres;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;
import java.util.Map;

/**
 * Élément d'une liste de choix.
 *
 * @param statut {@code PROPOSE} (valable aujourd'hui), {@code A_VENIR}, {@code CLOTURE}
 */
public record ElementListeDto(
        String id,
        String liste,
        String code,
        String libelle,
        int ordre,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateDebut,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateFin,
        Map<String, Object> attributs,
        String statut,
        String motifCloture
) {
}
