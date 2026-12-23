package com.example.Pointage_Cleanic.entities.productionchimie;

import com.example.Pointage_Cleanic.Enum.UniteChimie;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Matière première de la Chimie, extension d'un article du catalogue unique (lot 1 / 1e, D8) :
 * {@code articleId} obligatoire (famille matières premières ou emballages, unité chimie), au plus
 * une matière première par article. Code, nom et unité ne sont plus stockés : ils sont lus dans
 * l'article ({@code MatierePremiereService} les pose à chaque lecture, en lot) ; les anciennes
 * valeurs sont gardées en {@code *Origine} par la migration 0043. Le solde chimie
 * {@code quantiteEnStock} reste ici (dette nommée de D8).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "production_chimie_matieres_premieres")
public class MatierePremiere {

    @Id
    private String id;

    @Version
    private Long version;

    /** Article du catalogue unique (lot 1 / 1e). */
    private String articleId;

    /** Lu dans l'article, jamais stocké. */
    @Transient
    private String code;
    /** Libellé de l'article, jamais stocké. */
    @Transient
    private String nom;
    /** Unité de l'article, jamais stockée. */
    @Transient
    private UniteChimie unite;

    /** Valeurs d'avant le rattachement (migration 0043), historique seulement. */
    private String codeOrigine;
    private String nomOrigine;
    private UniteChimie uniteOrigine;
    private Double seuilCritique;
    /** Fournisseur principal de l'article (lot 1 / 1f), jamais stocké. */
    @Transient
    private String fournisseurId;
    /** Raison sociale du fournisseur principal de l'article, jamais stockée (sinon : {@link #fournisseurOrigine}). */
    @Transient
    private String fournisseur;
    /** Ancien fournisseur saisi en texte (renommé par la migration 0050), historique seulement. */
    private String fournisseurOrigine;

    /** Concentration en matière active (%, 0–100). Nombre, jamais texte. Null si non renseignée. */
    private Double matiereActivePct;
    /** La MP entre-t-elle dans le calcul de la matière active d'une formule (Fonction A). */
    private boolean compterDansMa;

    @JsonIgnore
    private byte[] ficheSecurite;
    private String ficheSecuriteNom;
    private String ficheSecuriteMimeType;
    private Long ficheSecuriteTaille;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    private String ficheSecuriteFichierId;

    private Double quantiteEnStock;
    private boolean actif;
    /** Motif de la dernière désactivation (plus de suppression, D4). */
    private String motifDesactivation;
    private String remarque;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}