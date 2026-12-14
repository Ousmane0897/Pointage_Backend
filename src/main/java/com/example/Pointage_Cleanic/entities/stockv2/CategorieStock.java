package com.example.Pointage_Cleanic.entities.stockv2;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Catégorie de produits, arborescente (parentId null = racine, niveau 0).
 * nbEnfants / nbProduits sont calculés à la lecture, pas stockés.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "stockv2_categories")
public class CategorieStock {

    @Id
    private String id;

    private String libelle;

    private String parentId;

    /** 0 = racine ; calculé depuis parentId. */
    private int niveau;

    private String description;

    /** Une catégorie ne se supprime pas (lot 1 / 1e) : elle se désactive ; {@code true} posé par la 0040. */
    private boolean actif;
    private String motifDesactivation;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
