package com.example.Pointage_Cleanic.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Règle des référentiels client, fournisseur et contrat client (lot 1 / 1f), avec son code et son statut :
 * <ul>
 *   <li>{@code TIERS_UTILISE} (409) : désactivation d'un client ou d'un fournisseur encore utilisé ;</li>
 *   <li>{@code DOUBLON} (409) : NINEA ou raison sociale déjà portés par une autre fiche ;</li>
 *   <li>{@code PLUSIEURS_EMPLOYES} (409) : un RIB d'une grille ne se recopie qu'à un seul employé ;</li>
 *   <li>{@code AUCUN_EMPLOYE} (409) : RIB d'une grille sans employé actif à qui le recopier ;</li>
 *   <li>{@code CONFLIT_CHAMP} (409) : une valeur déjà présente sur l'employé n'est jamais remplacée ;</li>
 *   <li>{@code SITE_HORS_CONTRAT} (400) : le contrat posé sur un site ne liste pas ce site ;</li>
 *   <li>{@code GRILLE_UTILISEE} (409) : désactivation d'une grille des salaires encore portée par un
 *       employé actif ou par un bulletin en brouillon.</li>
 * </ul>
 */
@Getter
public class ReferentielTiersException extends RuntimeException {

    private final String code;
    private final HttpStatus statut;

    private ReferentielTiersException(String code, HttpStatus statut, String message) {
        super(message);
        this.code = code;
        this.statut = statut;
    }

    public static ReferentielTiersException tiersUtilise(String message) {
        return new ReferentielTiersException("TIERS_UTILISE", HttpStatus.CONFLICT, message);
    }

    public static ReferentielTiersException doublon(String message) {
        return new ReferentielTiersException("DOUBLON", HttpStatus.CONFLICT, message);
    }

    public static ReferentielTiersException plusieursEmployes(String message) {
        return new ReferentielTiersException("PLUSIEURS_EMPLOYES", HttpStatus.CONFLICT, message);
    }

    /** Lot 1 / 1f, 0052 : valeur personnelle d'une grille sans employé actif à qui la recopier. */
    public static ReferentielTiersException aucunEmploye(String message) {
        return new ReferentielTiersException("AUCUN_EMPLOYE", HttpStatus.CONFLICT, message);
    }

    public static ReferentielTiersException siteHorsContrat(String message) {
        return new ReferentielTiersException("SITE_HORS_CONTRAT", HttpStatus.BAD_REQUEST, message);
    }

    public static ReferentielTiersException conflitChamp(String message) {
        return new ReferentielTiersException("CONFLIT_CHAMP", HttpStatus.CONFLICT, message);
    }

    public static ReferentielTiersException grilleUtilisee(String message) {
        return new ReferentielTiersException("GRILLE_UTILISEE", HttpStatus.CONFLICT, message);
    }
}
