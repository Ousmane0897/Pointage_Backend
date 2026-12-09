package com.example.Pointage_Cleanic.Dto.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;

import java.util.Map;
import java.util.Set;

/** Profil de droits (lot 1 / 1g, D9) ; {@code nombreComptes} : comptes actifs qui le portent. */
public record ProfilDto(
        String id,
        String code,
        String libelle,
        String description,
        NatureProfil nature,
        Map<String, NiveauDroit> droits,
        Set<DroitSensible> droitsSensibles,
        boolean doubleAuthentification,
        boolean actif,
        String origine,
        long nombreComptes,
        Long version) {
}
