package com.example.Pointage_Cleanic.Dto.parametres;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * Programmation d'une nouvelle version : valeur, date d'effet (aujourd'hui au plus tôt, sauf
 * l'exception de la paie) et motif obligatoire.
 */
public record ProgrammationParametreRequest(
        @NotNull Object valeur,
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateEffet,
        String motif
) {
}
