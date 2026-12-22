package com.example.Pointage_Cleanic.Dto.commercial;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;

/** Fin d'un contrat en cours : date (aujourd'hui par défaut) et motif (10 caractères minimum). */
public record FinContratPayload(@JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateFin, String motif) {
}
