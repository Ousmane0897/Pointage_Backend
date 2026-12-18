package com.example.Pointage_Cleanic.entities.finances;

import com.example.Pointage_Cleanic.entities.tiers.ContactTiers;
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
 * Fournisseur (lot 1 / 1f, D8, CDC §3, §8.1 et §11.5) : référentiel tenu par les Finances, lu par
 * le Stock (bon d'entrée, fournisseur principal d'un article), l'Industrie (réception de matières)
 * et le Terrain (produits phyto, par l'article) par identifiant ({@code ReferentielFournisseurLecture}).
 * Délais constatés et évaluation annuelle (Stock, CDC §8.1) : lot 3.
 *
 * <p>Code attribué par le serveur ({@code FRS-0001}) ; NINEA et raison sociale normalisée uniques ;
 * désactivation motivée, refusée si le fournisseur est encore utilisé (409 {@code TIERS_UTILISE}).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = Fournisseur.COLLECTION)
public class Fournisseur {

    public static final String COLLECTION = "fournisseurs";

    @Id
    private String id;

    @Version
    private Long version;

    private String code;
    private String raisonSociale;
    private String raisonSocialeNormalisee;
    private String ninea;
    private String adresse;
    private String ville;
    @Builder.Default
    private List<ContactTiers> contacts = new ArrayList<>();
    /** Code d'un élément de la liste {@code entreprise.conditionsPaiement} (facultatif). */
    private String conditionPaiement;

    /** Textes d'origine rattachés à cette fiche par la reprise (0050), normalisés. */
    @Builder.Default
    private List<String> valeursReprises = new ArrayList<>();

    private boolean actif;
    private String motifDesactivation;
    /** Fiche reprise fusionnée dans une autre (reprise 1f, cas {@code TIERS_PROCHE} tranché par LIER). */
    private String fusionneeDans;
    private String remarque;

    @CreatedBy
    private String creePar;
    @LastModifiedBy
    private String modifiePar;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
