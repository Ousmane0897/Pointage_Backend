package com.example.Pointage_Cleanic.Dto.comptes;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Motif d'une désactivation (10 caractères au moins, comme l'annulation d'une pièce). */
public record MotifRequest(@NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif) {
}
