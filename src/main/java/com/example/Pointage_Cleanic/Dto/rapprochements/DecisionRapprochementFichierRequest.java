package com.example.Pointage_Cleanic.Dto.rapprochements;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Décision sur un fichier à vérifier de la reprise 0055 (lot 1 / 1i) : {@code CONSERVER} ou
 * {@code RETIRER} (refusé pour un fichier seulement trop volumineux). Motif d'au moins 10 caractères ;
 * {@code version} du cas lu (409 s'il a changé).
 */
public record DecisionRapprochementFichierRequest(
        @NotNull Action action,
        @NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif,
        Long version) {

    public enum Action { CONSERVER, RETIRER }
}
