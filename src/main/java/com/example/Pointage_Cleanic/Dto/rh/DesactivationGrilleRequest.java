package com.example.Pointage_Cleanic.Dto.rh;

/** Désactivation d'une grille d'évaluation : motif obligatoire (au moins 10 caractères, contrôlé par le service). */
public record DesactivationGrilleRequest(String motif) {
}
