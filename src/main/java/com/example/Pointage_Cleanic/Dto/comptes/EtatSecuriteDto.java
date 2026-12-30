package com.example.Pointage_Cleanic.Dto.comptes;

import java.util.List;

/**
 * État de la sécurité (lot 1 / 1k, B6) : écran Paramètres et accès › « Sécurité et SMS », et
 * conditions de la future procédure de branchement du vrai fournisseur (annexe 1k de
 * {@code basculement-v3.md}). Aucun numéro, même masqué.
 *
 * @param fournisseurSms                    nom du fournisseur ({@code factice}, {@code aucun}…)
 * @param fournisseurDisponible             un envoi de SMS est possible
 * @param message                           message clair quand aucun fournisseur n'est disponible, sinon {@code null}
 * @param doubleAuthentificationDemandee    valeur de {@code securite.double-authentification.active}
 * @param doubleAuthentificationEffective   demandée et possible
 * @param raison                            pourquoi elle est (ou n'est pas) effective
 * @param comptesExigeant                   comptes actifs dont un profil actif exige le second facteur
 * @param comptesSansNumero                 parmi eux, ceux qui n'ont pas de numéro (403 {@code TELEPHONE_REQUIS} une fois effective)
 * @param comptesDirectionAvecNumero        comptes DIRECTION actifs ayant un numéro (au moins 2 avant le branchement)
 * @param conditionsBranchementReunies      0 compte sans numéro et au moins 2 comptes DIRECTION avec numéro
 * @param sansNumero                        les comptes sans numéro, pour les corriger
 */
public record EtatSecuriteDto(
        String fournisseurSms,
        boolean fournisseurDisponible,
        String message,
        boolean doubleAuthentificationDemandee,
        boolean doubleAuthentificationEffective,
        String raison,
        long comptesExigeant,
        long comptesSansNumero,
        long comptesDirectionAvecNumero,
        boolean conditionsBranchementReunies,
        List<CompteSansNumero> sansNumero) {

    /** Compte qui exige le second facteur sans numéro : identifiant et nom, rien d'autre. */
    public record CompteSansNumero(String compteId, String nomComplet, List<String> profils) {
    }
}
