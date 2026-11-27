package com.example.Pointage_Cleanic.services.parametres;

import java.util.ArrayList;
import java.util.List;

/**
 * Les entrées du catalogue des paramètres (lot 1 / 1c, D7), regroupées par module. Chaque
 * sous-branche y ajoute les règles chiffrées qu'elle sort du code ; la ChangeUnit qui reprend une
 * valeur existante écrit sa première version (auteur « migration »).
 *
 * <p>Valeur par défaut : celle du code ou du front avant 1c (aucun changement de comportement) ;
 * l'identité de l'entreprise a des défauts neutres (D16).
 */
public final class DefinitionsParametres {

    private DefinitionsParametres() {
    }

    public static List<DefinitionParametre> toutes() {
        List<DefinitionParametre> l = new ArrayList<>();
        return List.copyOf(l);
    }
}
