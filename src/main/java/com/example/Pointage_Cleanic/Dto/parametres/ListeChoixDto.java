package com.example.Pointage_Cleanic.Dto.parametres;

import java.util.List;

/** Une liste de choix avec ses éléments (tous, ou seulement ceux proposés à une date). */
public record ListeChoixDto(String id, String libelle, String module, List<String> attributs,
                            List<ElementListeDto> elements) {
}
