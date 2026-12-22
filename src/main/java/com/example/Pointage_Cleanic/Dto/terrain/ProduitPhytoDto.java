package com.example.Pointage_Cleanic.Dto.terrain;

import com.example.Pointage_Cleanic.Enum.terrain.CategoriePhyto;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Produit phytosanitaire tel que l'expose l'API (lot 1 / 1e) : l'entité n'est plus exposée.
 * {@code articleId} est obligatoire à la création ; {@code articleCode} et {@code nomCommercial}
 * viennent de l'article, en lecture seule (ignorés en écriture). L'état actif ne change que par
 * {@code /desactiver} et {@code /reactiver}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProduitPhytoDto {

    private String id;
    private String articleId;
    private String articleCode;
    private String nomCommercial;
    private String matiereActive;
    private CategoriePhyto categorie;
    private String numeroHomologation;
    private String doseRecommandee;
    private Integer delaiReentreeHeures;
    private Integer delaiAvantNouvelleApplicationJours;
    /** Lecture seule (1f) : fournisseur principal de l'article ; il se choisit dans le catalogue des articles. */
    private String fournisseurId;
    private String fournisseur;
    private String fournisseurOrigine;
    private String fdsUrl;
    private boolean actif;
    private String motifDesactivation;
    private LocalDateTime createdAt;

    public static ProduitPhytoDto de(ProduitPhytosanitaire p) {
        return ProduitPhytoDto.builder().id(p.getId()).articleId(p.getArticleId()).articleCode(p.getArticleCode())
                .nomCommercial(p.getNomCommercial()).matiereActive(p.getMatiereActive()).categorie(p.getCategorie())
                .numeroHomologation(p.getNumeroHomologation()).doseRecommandee(p.getDoseRecommandee())
                .delaiReentreeHeures(p.getDelaiReentreeHeures())
                .delaiAvantNouvelleApplicationJours(p.getDelaiAvantNouvelleApplicationJours())
                .fournisseurId(p.getFournisseurId()).fournisseur(p.getFournisseur())
                .fournisseurOrigine(p.getFournisseurOrigine()).fdsUrl(p.getFdsUrl()).actif(p.isActif())
                .motifDesactivation(p.getMotifDesactivation()).createdAt(p.getCreatedAt()).build();
    }
}
