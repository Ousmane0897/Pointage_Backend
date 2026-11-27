package com.example.Pointage_Cleanic.Dto.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.TypeParametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionParametre;

import java.util.List;

/** Une entrée du catalogue, pour l'écran « Seuils et listes ». */
public record DefinitionParametreDto(
        String cle,
        String libelle,
        String module,
        TypeParametre type,
        String unite,
        Double min,
        Double max,
        Object valeurParDefaut,
        List<String> valeursPermises,
        String dateReference,
        boolean premierDuMois,
        boolean editableDansSeuils,
        String ecranModule,
        String droitSaisie
) {
    public static DefinitionParametreDto de(DefinitionParametre d) {
        return new DefinitionParametreDto(d.cle(), d.libelle(), d.module(), d.type(), d.unite(), d.min(), d.max(),
                d.valeurParDefaut(), d.valeursPermises(), d.dateReference(), d.premierDuMois(),
                d.editableDansSeuils(), d.ecranModule(), DefinitionParametre.DROIT_SAISIE);
    }
}
