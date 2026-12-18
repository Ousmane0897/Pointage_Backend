package com.example.Pointage_Cleanic.Dto.rapprochements;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;

import java.time.Instant;
import java.util.List;

/**
 * Cas à trancher des tiers (lot 1 / 1f) : fiches client ou fournisseur proches, texte ambigu,
 * fournisseur d'un article divergent de celui de sa matière première ou de son produit phyto.
 *
 * @param objet      ce qui est à trancher : la fiche (code, raison sociale), le document (texte repris)
 *                   ou l'article (code, libellé ; {@code detail} = les deux fournisseurs)
 * @param candidats  fiches proposées, actives ou non
 */
public record RapprochementTiersDto(
        String id,
        NatureRapprochement nature,
        String collectionObjet,
        String objetId,
        String motif,
        Objet objet,
        List<Tiers> candidats,
        StatutRapprochement statut,
        Decision decision,
        Instant creeLe,
        Long version) {

    public record Objet(String code, String libelle, String detail) {
    }

    public record Tiers(String id, String code, String raisonSociale, boolean actif) {
    }

    public record Decision(String action, String cibleId, String motif, String auteurNom, Instant le) {
    }
}
