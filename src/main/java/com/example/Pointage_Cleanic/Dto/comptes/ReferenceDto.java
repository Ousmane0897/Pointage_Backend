package com.example.Pointage_Cleanic.Dto.comptes;

/**
 * Référence minimale lue par l'écran Comptes (lot 1 / 1g) : fiche du Personnel sans compte, ou
 * site du périmètre. Aucune donnée personnelle au-delà de l'identité et du poste.
 */
public record ReferenceDto(String id, String code, String libelle, String email, String detail) {
}
