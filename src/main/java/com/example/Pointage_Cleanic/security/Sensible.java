package com.example.Pointage_Cleanic.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Champ sensible.
 *
 * <ul>
 *   <li><b>journal d'audit</b> (lot 1 / 1b, D6) : tout champ annoté est écrit masqué ({@code "***"}),
 *       avant comme après ;</li>
 *   <li><b>masquage par droit</b> (lot 1 / 1g, D9), quand {@link #value()} cite un droit sensible :
 *       en lecture, la valeur devient {@code null} et son nom est listé dans {@code _masques} pour un
 *       compte qui n'a aucun des droits cités ({@code MasquageSensible}) ; en écriture, une valeur
 *       absente conserve celle de la base, une valeur envoyée renvoie 403 {@code CHAMP_SENSIBLE}
 *       ({@code ProtectionChampsSensibles}) ; dans les exports, la colonne est vide.</li>
 * </ul>
 * {@code SANTE} suit la règle fixe des données de santé : visible par {@code rh.absences} en
 * lecture et par la personne concernée (champ {@code employeId} de l'objet).
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Sensible {

    /** Droits sensibles dont un seul suffit pour voir la valeur ; vide = audit seulement. */
    com.example.Pointage_Cleanic.Enum.comptes.DroitSensible[] value() default {};
}
