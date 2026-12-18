package com.example.Pointage_Cleanic.Dto.stockv2;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.Sensible;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProduitDto {

    private String id;
    private String code;
    private String libelle;
    /**
     * Famille (code de la liste {@code stock.famillesArticles}) : remplace {@code typeProduit}
     * depuis 1e (Q-e1, 14/12).
     */
    private String famille;
    /** Libellé de la famille, lu dans la liste de choix (lecture seule). */
    private String familleLibelle;
    /** CONSOMMABLE ou DURABLE ; à défaut, DURABLE pour la famille MATERIEL, CONSOMMABLE sinon. */
    private NatureArticle nature;
    /** Obligatoire si {@code nature = DURABLE}. */
    private Integer dureeVieMois;
    private Double stockSecurite;
    private boolean suiviParLot;
    private String categorieId;
    private String categorieLibelle;
    private String sousCategorie;
    private UniteStock unite;
    /** Fournisseur principal (1f) ; vide ("") pour le retirer. */
    private String fournisseurPrincipalId;
    /** Lecture seule (1f) : raison sociale lue dans la fiche fournisseur. */
    private String fournisseurPrincipal;
    private double seuilAlerte;
    @Sensible(DroitSensible.PRIX_ACHAT)
    private long prixUnitaire;

    // --- 7.6 Valorisation (lecture seule via ce DTO ; écriture par les PATCH dédiés) ---
    private com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation methodeValorisation;
    @Sensible(DroitSensible.CA_SITES)
    private Long prixVente;

    private String photoUrl;
    private String photoNom;
    private String ficheTechniqueUrl;
    private String ficheTechniqueNom;
    private String ficheTechniqueMimeType;

    /** Somme du stock sur tous les sites (dénormalisé en lecture). */
    private Double quantiteTotale;

    /** Lecture seule : un article s'active et se désactive par les routes dédiées (1e). */
    private boolean actif;
    /** Lecture seule. */
    private String motifDesactivation;
    private String remarque;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
