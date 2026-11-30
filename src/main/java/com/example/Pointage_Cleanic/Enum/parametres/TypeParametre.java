package com.example.Pointage_Cleanic.Enum.parametres;

/**
 * Type de valeur d'un paramètre du catalogue (lot 1 / 1c, décision D7).
 *
 * <p>Représentation en base et dans l'API :
 * <ul>
 *   <li>{@code ENTIER} : nombre entier ({@code Long}) ;</li>
 *   <li>{@code DECIMAL} : nombre décimal ({@code Double}) ;</li>
 *   <li>{@code DUREE} : période ISO 8601 en texte ({@code "P6M"}, {@code "P90D"}) ;</li>
 *   <li>{@code BOOLEEN} ;</li>
 *   <li>{@code BAREME} : liste de tranches ou de paliers (objets) ;</li>
 *   <li>{@code JSON} : objet composite ;</li>
 *   <li>{@code TEXTE} : chaîne (identité de l'entreprise, D16) ;</li>
 *   <li>{@code ENUM} : chaîne prise dans une liste fermée déclarée au catalogue.</li>
 * </ul>
 * {@code TEXTE} et {@code ENUM} s'ajoutent aux types listés par D7 (écart consigné dans
 * docs/refonte/1c-parametres.md).
 */
public enum TypeParametre {
    ENTIER,
    DECIMAL,
    DUREE,
    BOOLEEN,
    BAREME,
    JSON,
    TEXTE,
    ENUM;

    /** Valeur simple, éditable telle quelle dans « Seuils et listes ». */
    public boolean estScalaire() {
        return this != BAREME && this != JSON;
    }
}
