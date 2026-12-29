package com.example.Pointage_Cleanic.Dto.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.security.Sensible;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Compte, vu de l'écran Paramètres et accès › Utilisateurs (lot 1 / 1g, CDC §13.1 : nom,
 * matricule, profil, périmètre, mode de connexion, état, dernière connexion). Jamais de mot de
 * passe ni d'empreinte.
 * <p>1k : {@code telephoneSecurite} (numéro du second facteur, en clair) sous la règle fixe
 * {@code COORDONNEES} (visible avec {@code rh.dossierEmploye} en lecture, donc par la Direction, masqué
 * pour un ADMIN seul) ; {@code telephoneSecuriteRenseigne} et {@code doubleAuthentification} restent
 * visibles, pour repérer les comptes sans numéro.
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
        @Sensible(DroitSensible.COORDONNEES) String telephoneSecurite,
        boolean telephoneSecuriteRenseigne,
        boolean doubleAuthentification,
        Long version) {
}
