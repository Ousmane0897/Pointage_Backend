package com.example.Pointage_Cleanic.exception;

import org.springframework.http.HttpStatus;

/**
 * Garde-fou de la gestion des comptes et des profils (lot 1 / 1g, D9) :
 * <ul>
 *   <li>403 {@code AUTO_MODIFICATION} : un compte ne modifie jamais ses propres profils, droits ou
 *       périmètre (ni un profil qu'il porte) ;</li>
 *   <li>403 {@code RESERVE_DIRECTION} : seul un compte DIRECTION attribue ou retire DIRECTION,
 *       ADMIN ou un droit sensible ;</li>
 *   <li>409 {@code DERNIERE_DIRECTION} : il reste toujours au moins un compte DIRECTION actif ;</li>
 *   <li>409 {@code COMPTE_EXISTANT} : e-mail ou fiche du Personnel déjà rattachés à un compte.</li>
 * </ul>
 */
public class GardeFouComptesException extends RuntimeException {

    private final HttpStatus statut;
    private final String code;

    public GardeFouComptesException(HttpStatus statut, String code, String message) {
        super(message);
        this.statut = statut;
        this.code = code;
    }

    public static GardeFouComptesException autoModification() {
        return new GardeFouComptesException(HttpStatus.FORBIDDEN, "AUTO_MODIFICATION",
                "Un compte ne peut pas modifier ses propres profils, droits ou périmètre.");
    }

    public static GardeFouComptesException reserveDirection() {
        return new GardeFouComptesException(HttpStatus.FORBIDDEN, "RESERVE_DIRECTION",
                "Seul un compte Direction peut attribuer ou retirer les profils DIRECTION et ADMIN ou un droit sensible.");
    }

    public static GardeFouComptesException derniereDirection() {
        return new GardeFouComptesException(HttpStatus.CONFLICT, "DERNIERE_DIRECTION",
                "Il doit toujours rester au moins un compte Direction actif.");
    }

    public static GardeFouComptesException compteExistant(String message) {
        return new GardeFouComptesException(HttpStatus.CONFLICT, "COMPTE_EXISTANT", message);
    }

    public HttpStatus getStatut() {
        return statut;
    }

    public String getCode() {
        return code;
    }
}
