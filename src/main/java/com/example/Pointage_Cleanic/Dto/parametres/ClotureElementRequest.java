package com.example.Pointage_Cleanic.Dto.parametres;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;

/** Clôture d'un élément de liste : à partir de {@code dateFin} (aujourd'hui au plus tôt), il n'est plus proposé. */
public record ClotureElementRequest(
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateFin,
        String motif
) {
}
