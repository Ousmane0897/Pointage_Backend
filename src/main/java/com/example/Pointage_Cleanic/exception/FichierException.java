package com.example.Pointage_Cleanic.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Règles des fichiers (lot 1 / 1i, D12), avec leur code et leur statut :
 * <ul>
 *   <li>{@code FICHIER_VIDE} (400) : contenu vide ;</li>
 *   <li>{@code TROP_VOLUMINEUX} (413) : au-delà du paramètre {@code fichiers.tailleMaxMo} ;</li>
 *   <li>{@code TYPE_NON_ADMIS} (415) : type reconnu par la signature hors des types de la catégorie ;</li>
 *   <li>{@code FICHIER_INACTIF} (409) : remplacement ou retrait d'un fichier déjà remplacé ou retiré ;</li>
 *   <li>{@code CATEGORIE_NON_ADMISE} (400) : catégorie sans objet pour ce propriétaire.</li>
 * </ul>
 */
@Getter
public class FichierException extends RuntimeException {

    private final String code;
    private final HttpStatus statut;

    private FichierException(String code, HttpStatus statut, String message) {
        super(message);
        this.code = code;
        this.statut = statut;
    }

    public static FichierException vide() {
        return new FichierException("FICHIER_VIDE", HttpStatus.BAD_REQUEST, "Le fichier est vide.");
    }

    public static FichierException tropVolumineux(long maxOctets) {
        long mo = Math.max(1, maxOctets / (1024 * 1024));
        return new FichierException("TROP_VOLUMINEUX", HttpStatus.PAYLOAD_TOO_LARGE,
                "Le fichier dépasse la taille maximale (" + mo + " Mo).");
    }

    public static FichierException typeNonAdmis(String type, String categorie) {
        return new FichierException("TYPE_NON_ADMIS", HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Type de fichier refusé pour « " + categorie + " » : " + type + ".");
    }

    public static FichierException inactif() {
        return new FichierException("FICHIER_INACTIF", HttpStatus.CONFLICT,
                "Ce fichier a déjà été remplacé ou retiré.");
    }

    public static FichierException categorieNonAdmise(String categorie, String proprietaire) {
        return new FichierException("CATEGORIE_NON_ADMISE", HttpStatus.BAD_REQUEST,
                "La catégorie « " + categorie + " » ne s'applique pas à « " + proprietaire + " ».");
    }
}
