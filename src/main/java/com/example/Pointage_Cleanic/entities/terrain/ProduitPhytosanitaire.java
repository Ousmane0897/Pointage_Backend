package com.example.Pointage_Cleanic.entities.terrain;

import com.example.Pointage_Cleanic.Enum.terrain.CategoriePhyto;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Produit phytosanitaire du Terrain, extension d'un article du catalogue unique (lot 1 / 1e, D8) :
 * {@code articleId} obligatoire (famille CONSOMMABLES), au plus un produit par article. Le nom
 * commercial est le libellé de l'article, lu à chaque lecture et jamais stocké (l'ancienne valeur
 * est gardée en {@code nomCommercialOrigine} par la migration 0044). Exposé par
 * {@code ProduitPhytoDto}, plus directement.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@Document(collection = "produits_phyto")
public class ProduitPhytosanitaire {

    @Id
    private String id;

    /** Article du catalogue unique (lot 1 / 1e). */
    private String articleId;

    /** Libellé de l'article, jamais stocké. */
    @Transient
    private String nomCommercial;
    /** Code de l'article, jamais stocké. */
    @Transient
    private String articleCode;
    /** Nom d'avant le rattachement (migration 0044), historique seulement. */
    private String nomCommercialOrigine;
    private String matiereActive;
    private CategoriePhyto categorie;

    private String numeroHomologation;

    private String doseRecommandee;
    private Integer delaiReentreeHeures;
    private Integer delaiAvantNouvelleApplicationJours;
    /** Fournisseur principal de l'article (lot 1 / 1f), jamais stocké. */
    @Transient
    private String fournisseurId;
    /** Raison sociale du fournisseur principal de l'article, jamais stockée (sinon : {@link #fournisseurOrigine}). */
    @Transient
    private String fournisseur;
    /** Ancien fournisseur saisi en texte (renommé par la migration 0050), historique seulement. */
    private String fournisseurOrigine;
    private String fdsUrl;

    private boolean actif;
    /** Motif de la dernière désactivation (plus de suppression, D4). */
    private String motifDesactivation;

    private LocalDateTime createdAt;
}