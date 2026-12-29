package com.example.Pointage_Cleanic.Dto.comptes;

/**
 * Numéro du second facteur, vu par son titulaire (lot 1 / 1k) : toujours masqué
 * ({@code +221 •• ••• •• 34}), jamais en clair.
 *
 * @param telephoneMasque          numéro masqué, {@code null} si aucun
 * @param doubleAuthentificationExigee un profil actif du compte l'exige
 * @param verificationParSms       un fournisseur SMS est disponible : le changement passe par un code
 */
public record TelephoneSecuriteDto(String telephoneMasque, boolean doubleAuthentificationExigee,
                                   boolean verificationParSms) {
}
