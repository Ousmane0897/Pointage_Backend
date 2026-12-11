package com.example.Pointage_Cleanic.Dto.rapprochements;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Décision sur un cas du Personnel (lot 1 / 1d). Actions permises selon le cas :
 * <ul>
 *   <li>fiche legacy : {@code LIER} à une fiche ({@code cibleId}), {@code CREER} une fiche, {@code IGNORER} ;</li>
 *   <li>doublon probable : {@code DISTINCTS} (personnes différentes) ou {@code MEME_PERSONNE}
 *       ({@code cibleId} = fiche à garder ; <b>aucune fusion</b> : la RH désactive les autres) ;
 *       téléphone en double : {@code LIER} ({@code cibleId} = fiche qui garde le numéro) ou {@code IGNORER} ;</li>
 *   <li>libellé de site : {@code LIER} à un site ({@code cibleId}) ou {@code IGNORER}.</li>
 * </ul>
 * Motif d'au moins 10 caractères ; {@code version} du cas lu (409 s'il a changé).
 */
public record DecisionRapprochementFicheRequest(
        @NotNull Action action,
        String cibleId,
        @NotBlank @Size(min = 10, message = "Le motif doit contenir au moins 10 caractères.") String motif,
        Long version) {

    public enum Action { LIER, CREER, IGNORER, DISTINCTS, MEME_PERSONNE }
}
