package com.example.Pointage_Cleanic.Dto.referentiels;

/**
 * Rattachement d'une raison sociale saisie (import Excel des sites, lot 1 / 1f) à une fiche client
 * active : {@code UNIQUE} (le client est renvoyé), {@code AUCUN} ou {@code PLUSIEURS} (la ligne
 * d'import est en erreur : rien n'est deviné).
 */
public record ResolutionClientDto(Statut statut, int nombre, ClientReferenceDto client) {

    public enum Statut { AUCUN, UNIQUE, PLUSIEURS }
}
