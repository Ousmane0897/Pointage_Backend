package com.example.Pointage_Cleanic.Enum.stockv2;

/**
 * Nature d'un article (CDC §8.1 « Catalogue unique », lot 1 / 1e) : un consommable est facturé en
 * entier chaque mois ; un durable a une durée de vie en mois (obligatoire). Enum et non liste de
 * choix (écart 3 de 1e, accepté le 14/12) : la nature porte une règle.
 */
public enum NatureArticle {
    CONSOMMABLE,
    DURABLE
}
