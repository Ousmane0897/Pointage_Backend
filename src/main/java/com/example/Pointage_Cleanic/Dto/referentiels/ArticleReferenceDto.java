package com.example.Pointage_Cleanic.Dto.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.security.Sensible;

/**
 * Article tel que le lisent les autres modules (lot 1 / 1e, D8) : de quoi le choisir dans un
 * sélecteur et l'afficher. La fiche complète reste sous {@code /api/stock/produits}. Le coût
 * courant est un prix d'achat : masqué sans {@code PRIX_ACHAT}.
 */
public record ArticleReferenceDto(String id, String code, String libelle, String famille, String familleLibelle,
                                  NatureArticle nature, UniteStock unite, String categorieId, boolean suiviParLot,
                                  Integer dureeVieMois, boolean actif,
                                  @Sensible(DroitSensible.PRIX_ACHAT) Long coutUnitaire) {

    public static ArticleReferenceDto de(ProduitStock a, String familleLibelle) {
        return new ArticleReferenceDto(a.getId(), a.getCode(), a.getLibelle(), a.getFamille(), familleLibelle,
                a.getNature(), a.getUnite(), a.getCategorieId(), a.isSuiviParLot(), a.getDureeVieMois(), a.isActif(),
                a.getPrixUnitaire());
    }
}
