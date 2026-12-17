package com.example.Pointage_Cleanic.Dto.referentiels;

import com.example.Pointage_Cleanic.entities.finances.Fournisseur;

/**
 * Fournisseur tel que le lisent les autres modules (lot 1 / 1f, D8) : sélecteurs du bon d'entrée,
 * de l'article et de la réception chimie. La fiche complète reste sous {@code /api/finances/fournisseurs}.
 */
public record FournisseurReferenceDto(String id, String code, String raisonSociale, String ninea, String ville,
                                      boolean actif) {

    public static FournisseurReferenceDto de(Fournisseur f) {
        return new FournisseurReferenceDto(f.getId(), f.getCode(), f.getRaisonSociale(), f.getNinea(), f.getVille(),
                f.isActif());
    }
}
