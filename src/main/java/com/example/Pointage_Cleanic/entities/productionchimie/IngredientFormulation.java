package com.example.Pointage_Cleanic.entities.productionchimie;

import com.example.Pointage_Cleanic.Enum.UniteChimie;
import lombok.AllArgsConstructor;
import org.springframework.data.annotation.Transient;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IngredientFormulation {
    private String matierePremiereId;
    /**
     * Copie du libellé de l'article, écrite par le serveur (lot 1 / 1e, E7) : la valeur envoyée par
     * le client est ignorée. Les versions passées gardent leur copie (historique figé).
     */
    private String matierePremiereNom;

    /** Article de la matière première, résolu à la lecture en lot, jamais stocké (E7). */
    @Transient
    private String articleId;
    @Transient
    private String articleCode;
    @Transient
    private String articleLibelle;
    /** Unité de l'article ; {@link #unite} reste l'unité du dosage. */
    @Transient
    private UniteChimie articleUnite;
    /** Quantité pour le lot de référence. Optionnel si {@code qs} ou {@code ingredientComplement}. */
    private Double dosage;
    private UniteChimie unite;
    private Integer ordre;
    private String remarque;

    /** Ligne de complément « qsp » (ex. eau) : sa quantité est calculée automatiquement (Fonction B). */
    private boolean ingredientComplement;
    /** Ligne « quantité suffisante » (ex. soude) : sans valeur fixe, ignorée par tous les calculs. */
    private boolean qs;
}