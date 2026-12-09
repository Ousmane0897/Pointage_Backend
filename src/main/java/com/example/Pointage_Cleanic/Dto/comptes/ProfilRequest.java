package com.example.Pointage_Cleanic.Dto.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;
import java.util.Set;

/**
 * Création ou modification d'un profil (lot 1 / 1g). Les droits sont donnés par sous-rubrique du
 * catalogue ({@code GET /api/parametres/profils/catalogue}) ; une clé inconnue est refusée (400).
 */
public record ProfilRequest(
        String code,
        @NotBlank String libelle,
        String description,
        NatureProfil nature,
        Map<String, NiveauDroit> droits,
        Set<DroitSensible> droitsSensibles,
        boolean doubleAuthentification,
        Long version) {
}
