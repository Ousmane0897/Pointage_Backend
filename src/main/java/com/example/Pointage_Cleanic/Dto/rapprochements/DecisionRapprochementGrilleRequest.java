package com.example.Pointage_Cleanic.Dto.rapprochements;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Décision sur un champ de paie d'une grille (lot 1 / 1f, migration 0052) : {@code EMPLOYEUR} ou
 * {@code IGNORER} pour un n° IPRES ou CSS ; {@code EMPLOYE} ou {@code IGNORER} pour un RIB ou une
 * banque. Motif d'au moins 10 caractères ; {@code version} du cas lu (409 s'il a changé).
 */
public record DecisionRapprochementGrilleRequest(
        @NotNull Action action,
        @NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif,
        Long version) {

    public enum Action { EMPLOYEUR, EMPLOYE, IGNORER }
}
