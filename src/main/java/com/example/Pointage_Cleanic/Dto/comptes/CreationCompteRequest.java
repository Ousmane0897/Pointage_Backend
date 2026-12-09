package com.example.Pointage_Cleanic.Dto.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Création d'un compte (lot 1 / 1g, D9, CDC §13.1 : « un compte part toujours d'une fiche du
 * Personnel »).
 *
 * <ul>
 *   <li>{@code INTERNE} : {@code employeId} obligatoire ; nom, prénom, poste et, à défaut,
 *       l'e-mail sont lus dans la fiche, jamais ressaisis ;</li>
 *   <li>{@code EXTERNE} (cabinet, auditeur) : e-mail, nom et {@code dateExpiration} obligatoires.</li>
 * </ul>
 * Le mot de passe initial (8 caractères au moins) devra être changé à la première connexion.
 */
public record CreationCompteRequest(
        @NotNull TypeCompte type,
        String employeId,
        String email,
        String prenom,
        String nom,
        LocalDate dateExpiration,
        List<String> profilIds,
        List<String> siteIds,
        @NotNull @Size(min = 8, message = "Le mot de passe initial doit contenir au moins 8 caractères.") String motDePasseInitial) {
}
