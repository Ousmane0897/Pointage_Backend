package com.example.Pointage_Cleanic.Dto.comptes;

import java.util.List;

/** Catalogue des rubriques et sous-rubriques réglables (matrice des profils, aperçu du menu). */
public record CatalogueDroitsDto(List<RubriqueDto> rubriques, List<SensibleDto> droitsSensibles) {

    public record RubriqueDto(String code, String libelle, List<SousRubriqueDto> sousRubriques) {
    }

    public record SousRubriqueDto(String cle, String libelle, String groupe, boolean lecturePure) {
    }

    public record SensibleDto(String code, String libelle) {
    }
}
