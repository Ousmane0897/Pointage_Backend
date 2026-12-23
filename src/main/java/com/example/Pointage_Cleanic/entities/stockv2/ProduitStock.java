package com.example.Pointage_Cleanic.entities.stockv2;

import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Article du catalogue unique (lot 1 / 1e, D8, CDC §8.1) : collection {@code articles}, ancienne
 * {@code stockv2_produits} renommée par la ChangeUnit 0039 (ids conservés). Propriétaire : le Stock ;
 * les autres modules le lisent par identifiant ({@code ReferentielArticleLecture}). La classe garde
 * son nom jusqu'au lot 3 (écart 2 de 1e).
 *
 * <p>Le stock physique n'est PAS porté ici : il vit dans {@link StockParSite} (un solde par couple
 * produit/site). {@code quantiteTotale} est dénormalisée à la lecture (somme des soldes).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = ProduitStock.COLLECTION)
public class ProduitStock {

    public static final String COLLECTION = "articles";

    @Id
    private String id;

    /**
     * Verrou optimiste (lot 1 / 1a, décision D1.4) : un enregistrement fondé sur une lecture
     * périmée échoue (409 CONFLIT_VERSION) au lieu d'écraser une modification concurrente.
     * Jamais exposé ni accepté par l'API. Initialisé à 0 sur l'existant par la ChangeUnit 0011.
     */
    @Version
    private Long version;

    private String code;

    private String libelle;

    /** Code d'un élément de la liste de choix {@code stock.famillesArticles} (6 familles du CDC §8.1). */
    private String famille;
    /** Ancien type de produit (avant 1e), gardé par la migration 0040 ; jamais exposé. */
    private String typeProduitOrigine;
    private NatureArticle nature;
    /** Durée de vie en mois, obligatoire pour un article DURABLE. */
    private Integer dureeVieMois;
    /** Stock de sécurité (CDC §8.1), dans l'unité de l'article. */
    private Double stockSecurite;
    /** Suivi par lot (CDC §8.1). */
    private boolean suiviParLot;

    private String categorieId;
    private String sousCategorie;

    private UniteStock unite;
    /** Fournisseur principal (lot 1 / 1f, D8) : fiche {@code fournisseurs}. */
    private String fournisseurPrincipalId;
    /** Raison sociale du fournisseur principal : instantané écrit par le serveur (ancien texte avant la 0050). */
    private String fournisseurPrincipal;

    /** Seuil d'alerte global du produit (peut être surchargé par site dans StockParSite). */
    private double seuilAlerte;

    /**
     * Prix unitaire en FCFA (entier). Sémantique 7.6 : « coût unitaire courant » du produit.
     * Statique si {@code methodeValorisation = FIXE} (saisi manuellement), recalculé automatiquement
     * par le serveur à chaque entrée si CUMP / DERNIER_PRIX.
     */
    private long prixUnitaire;

    // --- 7.6 Valorisation financière (champs optionnels, rétro-compatibles) ---
    /**
     * Override de la méthode de valorisation pour ce produit. {@code null} = hérite de la méthode
     * globale ({@code ParametrageValorisation.methodeDefaut}), à défaut {@code FIXE}.
     * Non éditable via le formulaire produit 7.3 : seul l'endpoint PATCH dédié l'écrit.
     */
    private com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation methodeValorisation;
    /**
     * Prix de vente unitaire en FCFA (entier), pour le calcul des marges. {@code null} si non défini.
     * Non éditable via le formulaire produit 7.3 : seul l'endpoint PATCH dédié l'écrit.
     */
    private Long prixVente;

    @JsonIgnore
    private byte[] photo;
    private String photoNom;
    private String photoMimeType;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    private String photoFichierId;

    @JsonIgnore
    private byte[] ficheTechnique;
    private String ficheTechniqueNom;
    private String ficheTechniqueMimeType;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    private String ficheTechniqueFichierId;

    private boolean actif;
    /** Motif de la dernière désactivation (plus de suppression, lot 1 / 1e). */
    private String motifDesactivation;
    private String remarque;

    /** Identifiants des fiches des listes reprises (produits legacy, migration 0041). */
    @Builder.Default
    private List<String> idsHistoriques = new ArrayList<>();

    /** Compte qui a créé, puis modifié en dernier, l'article (D6, {@code AuditorAware}). */
    @CreatedBy
    private String creePar;
    @LastModifiedBy
    private String modifiePar;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
