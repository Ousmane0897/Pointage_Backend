package com.example.Pointage_Cleanic.Dto.rh;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * Nouvelle version des paramètres de paie (lot 1 / 1c) : les valeurs renseignées dans
 * {@code valeurs} prennent effet à {@code dateEffet} (1er d'un mois), avec un motif obligatoire.
 */
public record ProgrammationParametresPaieRequest(
        @NotNull ParametresPaieDto valeurs,
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateEffet,
        String motif
) {
}
