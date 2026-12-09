package com.example.Pointage_Cleanic.Dto.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Compte, vu de l'écran Paramètres et accès › Utilisateurs (lot 1 / 1g, CDC §13.1 : nom,
 * matricule, profil, périmètre, mode de connexion, état, dernière connexion). Jamais de mot de
 * passe ni d'empreinte.
 */
public record CompteDto(
        String id,
        String employeId,
        String matricule,
        TypeCompte type,
        ModeConnexion modeConnexion,
        String email,
        String prenom,
        String nom,
        String poste,
        List<String> profilIds,
        List<String> profils,
        List<String> siteIds,
        boolean actif,
        String motifDesactivation,
        LocalDate dateExpiration,
        LocalDate desactivationProgrammeeLe,
        Instant derniereConnexion,
        Instant verrouilleJusqua,
        boolean aRelier,
        boolean mustChangePassword,
        Long version) {
}
