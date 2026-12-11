package com.example.Pointage_Cleanic.Dto.rapprochements;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Décision sur un compte sans fiche (lot 1 / 1d) : {@code LIER} à une fiche du Personnel sans compte
 * ({@code employeId}), le passer en accès {@code EXTERNE} (date de fin obligatoire) ou en compte
 * {@code TECHNIQUE}. Motif d'au moins 10 caractères ; {@code version} du cas lu (409 si modifié).
 */
public record DecisionRapprochementCompteRequest(
        @NotNull Action action,
        String employeId,
        LocalDate dateExpiration,
        @NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif,
        Long version) {

    public enum Action { LIER, EXTERNE, TECHNIQUE }
}
