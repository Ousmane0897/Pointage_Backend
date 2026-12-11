package com.example.Pointage_Cleanic.security.masquage;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * Objet qui porte des champs {@code @Sensible(COORDONNEES)} (lot 1 / 1d) : de quoi appliquer la
 * règle fixe sans relire la fiche. Jamais sérialisé.
 */
public interface CoordonneesPersonne {

    /** Fiche du Personnel de la personne. */
    @JsonIgnore
    String personneId();

    /** Fiche de son supérieur hiérarchique, ou {@code null}. */
    @JsonIgnore
    String superieurDeLaPersonne();

    /** Sites de ses affectations en cours. */
    @JsonIgnore
    List<String> sitesDeLaPersonne();
}
