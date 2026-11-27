package com.example.Pointage_Cleanic.Dto.parametres;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Map;

/**
 * Ajout d'un élément (code, libellé, ordre, attributs, date de début) ou modification de son
 * libellé, de son ordre et de ses attributs (le code et les dates ne changent pas).
 */
public record ElementListeRequest(
        @Size(max = 60) String code,
        @NotBlank @Size(max = 120) String libelle,
        Integer ordre,
        Map<String, Object> attributs,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateDebut
) {
}
