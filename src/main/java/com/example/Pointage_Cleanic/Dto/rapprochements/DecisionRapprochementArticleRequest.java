package com.example.Pointage_Cleanic.Dto.rapprochements;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Décision sur un cas du catalogue (lot 1 / 1e). Actions permises selon le cas :
 * <ul>
 *   <li>famille d'un article : {@code LIER} ({@code cibleId} = code de famille) ; {@code IGNORER}
 *       pour un reclassement proposé seulement ;</li>
 *   <li>produit de l'ancien catalogue : {@code LIER} à un article, {@code CREER} (article inactif),
 *       {@code IGNORER} ;</li>
 *   <li>matière première, produit phyto : {@code LIER} à un article ou {@code CREER} ;</li>
 *   <li>unité d'un article créé par la reprise phyto ({@code UNITE_A_CONFIRMER}) : {@code CONFIRMER}
 *       ({@code cibleId} = unité, la même pour confirmer, une autre pour corriger) ;</li>
 *   <li>groupe du parc matériel : {@code LIER} à un article MATERIEL ou {@code CREER}
 *       ({@code cibleId} facultatif = code de l'article créé, {@code MAT-} + type sinon).</li>
 * </ul>
 * Motif d'au moins 10 caractères ; {@code version} du cas lu (409 s'il a changé).
 */
public record DecisionRapprochementArticleRequest(
        @NotNull Action action,
        String cibleId,
        @NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif,
        Long version) {

    public enum Action { LIER, CREER, IGNORER, CONFIRMER }
}
