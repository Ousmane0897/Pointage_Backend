package com.example.Pointage_Cleanic.Dto.rapprochements;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.security.Sensible;

import java.time.Instant;
import java.util.List;

/**
 * Cas à trancher d'un champ de paie personnel d'une grille des salaires (lot 1 / 1f, migration 0052).
 *
 * @param champ             {@code numeroIpres}, {@code numeroCss}, {@code rib} ou {@code banque}
 * @param valeur            valeur mise de côté (masquée sans {@code SALAIRES}) ; nulle une fois tranché
 * @param actionsPermises   {@code EMPLOYEUR}/{@code IGNORER} (IPRES, CSS) ou {@code EMPLOYE}/{@code IGNORER} (RIB, banque)
 * @param employes          employés actifs rattachés à la grille ({@code EMPLOYE} : exactement un)
 */
public record RapprochementGrilleDto(
        String id,
        String motif,
        String grilleId,
        String grilleCode,
        String grilleLibelle,
        String champ,
        @Sensible(DroitSensible.SALAIRES) String valeur,
        List<String> actionsPermises,
        List<Employe> employes,
        StatutRapprochement statut,
        RapprochementTiersDto.Decision decision,
        Instant creeLe,
        Long version) {

    public record Employe(String id, String matricule, String nom, String prenom) {
    }
}
