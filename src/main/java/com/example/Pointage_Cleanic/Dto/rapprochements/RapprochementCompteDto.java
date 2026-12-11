package com.example.Pointage_Cleanic.Dto.rapprochements;

import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;

import java.time.Instant;
import java.util.List;

/**
 * Cas de rapprochement d'un compte sans fiche du Personnel (lot 1 / 1d), pour l'écran Paramètres et
 * accès › Rapprochement des comptes. Le compte est décrit par son identité de connexion ; les fiches
 * candidates par leur résumé (sans coordonnées).
 */
public record RapprochementCompteDto(
        String id,
        String compteId,
        String email,
        String prenom,
        String nom,
        boolean compteActif,
        String motif,
        List<FicheCandidate> candidats,
        StatutRapprochement statut,
        DecisionCompte decision,
        Instant creeLe,
        Long version) {

    /** Fiche proposée ; {@code dejaLiee} : un autre compte la porte déjà (choix refusé, 409). */
    public record FicheCandidate(String id, String matricule, String nom, String prenom, String poste, boolean dejaLiee) {
    }

    public record DecisionCompte(String action, String employeId, String motif, String auteurNom, Instant le) {
    }
}
