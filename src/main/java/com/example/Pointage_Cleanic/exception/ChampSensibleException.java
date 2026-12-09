package com.example.Pointage_Cleanic.exception;

/**
 * Écriture d'un champ sensible sans le droit correspondant (lot 1 / 1g, C2) : 403
 * {@code CHAMP_SENSIBLE}. Le message ne contient que le nom du champ, jamais une valeur.
 */
public class ChampSensibleException extends RuntimeException {

    private final String champ;

    public ChampSensibleException(String champ) {
        super("Vous n'avez pas le droit de modifier le champ « " + champ + " ».");
        this.champ = champ;
    }

    public String getChamp() {
        return champ;
    }
}
