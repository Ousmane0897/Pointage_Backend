package com.example.Pointage_Cleanic.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Refus métier sur un paramètre daté ou une liste de choix (lot 1 / 1c), avec son code d'erreur :
 * <ul>
 *   <li>422 {@code DATE_EFFET_PASSEE} : date d'effet (ou de début) antérieure à aujourd'hui, ou
 *       hors des mois permis pour la paie ;</li>
 *   <li>422 {@code PARAMETRE_INVALIDE} : valeur hors type ou hors bornes, motif absent ;</li>
 *   <li>409 {@code VERSION_EN_VIGUEUR} : version déjà atteinte (immuable) ou déjà annulée ;</li>
 *   <li>409 {@code DOUBLON} : une autre valeur est déjà programmée pour la clé à cette date ;</li>
 *   <li>404 {@code PARAMETRE_INCONNU} : clé ou version absente du catalogue ou de la base.</li>
 * </ul>
 * Traduite par {@code GlobalExceptionHandler} en {@code {error, message}}, et par
 * {@code TerrainExceptionHandler} au format Terrain pour les routes de ce module.
 */
@Getter
public class ParametreException extends RuntimeException {

    public static final String DATE_EFFET_PASSEE = "DATE_EFFET_PASSEE";
    public static final String PARAMETRE_INVALIDE = "PARAMETRE_INVALIDE";
    public static final String VERSION_EN_VIGUEUR = "VERSION_EN_VIGUEUR";
    public static final String PARAMETRE_INCONNU = "PARAMETRE_INCONNU";
    public static final String DOUBLON = "DOUBLON";

    private final String code;
    private final HttpStatus status;

    private ParametreException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public static ParametreException dateEffetPassee(String message) {
        return new ParametreException(DATE_EFFET_PASSEE, HttpStatus.UNPROCESSABLE_ENTITY, message);
    }

    public static ParametreException invalide(String message) {
        return new ParametreException(PARAMETRE_INVALIDE, HttpStatus.UNPROCESSABLE_ENTITY, message);
    }

    public static ParametreException versionEnVigueur(String message) {
        return new ParametreException(VERSION_EN_VIGUEUR, HttpStatus.CONFLICT, message);
    }

    public static ParametreException doublon(String message) {
        return new ParametreException(DOUBLON, HttpStatus.CONFLICT, message);
    }

    public static ParametreException inconnu(String message) {
        return new ParametreException(PARAMETRE_INCONNU, HttpStatus.NOT_FOUND, message);
    }
}
