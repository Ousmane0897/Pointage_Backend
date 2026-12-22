package com.example.Pointage_Cleanic.Dto.rapprochements;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Décision sur un cas à trancher des tiers (lot 1 / 1f, reprises 0049 et 0050) :
 * <ul>
 *   <li>fiches proches ({@code TIERS_PROCHE}) : {@code LIER} ({@code cibleId} = fiche gardée ; la
 *       fiche du cas y est fusionnée puis désactivée) ou {@code DISTINCTS} ;</li>
 *   <li>texte porté par plusieurs fiches ({@code TIERS_AMBIGU}) : {@code LIER} à l'une d'elles ;</li>
 *   <li>fournisseur divergent ({@code FOURNISSEUR_DIVERGENT}) : {@code LIER} (l'article prend la fiche
 *       choisie) ou {@code DISTINCTS} (l'article garde le sien).</li>
 * </ul>
 * Motif d'au moins 10 caractères ; {@code version} du cas lu (409 s'il a changé).
 */
public record DecisionRapprochementTiersRequest(
        @NotNull Action action,
        String cibleId,
        @NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif,
        Long version) {

    public enum Action { LIER, DISTINCTS }
}
