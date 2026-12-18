package com.example.Pointage_Cleanic.Dto.productionchimie;

import com.example.Pointage_Cleanic.Enum.UniteChimie;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MatierePremiereDto {

    private String id;

    /** Article du catalogue unique (lot 1 / 1e), obligatoire à la création. */
    private String articleId;

    /** Code, libellé et unité de l'article : en lecture seule, ignorés en écriture. */
    private String code;
    private String nom;
    private UniteChimie unite;

    @NotNull
    @PositiveOrZero
    private Double seuilCritique;

    /**
     * Lecture seule (1f) : fournisseur principal de l'article (fiche et raison sociale) ; il se
     * choisit dans le catalogue des articles. {@code fournisseurOrigine} : ancien texte.
     */
    private String fournisseurId;
    private String fournisseur;
    private String fournisseurOrigine;

    /** Concentration en matière active (%, 0–100). Nombre, jamais texte. Null si non renseignée. */
    @PositiveOrZero
    @DecimalMax("100.0")
    private Double matiereActivePct;

    /** La MP entre-t-elle dans le calcul de la matière active d'une formule (Fonction A). */
    private boolean compterDansMa;

    private String ficheSecuriteUrl;
    private String ficheSecuriteNom;

    @PositiveOrZero
    private Double quantiteEnStock;

    private boolean actif;
    private String motifDesactivation;
    private String remarque;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}