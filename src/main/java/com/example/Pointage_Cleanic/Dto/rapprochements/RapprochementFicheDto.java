package com.example.Pointage_Cleanic.Dto.rapprochements;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;

import java.time.Instant;
import java.util.List;

/**
 * Cas à trancher du Personnel (lot 1 / 1d) : doublon probable entre fiches (0031), fiche legacy
 * sans lien sûr (0032), libellé de site d'affectation sans site unique (0030). Pour le panneau
 * « Cas à trancher » de la Gestion du personnel ; les fiches sont décrites par leur résumé, sans
 * coordonnées.
 *
 * @param objet       ce qui est à rapprocher : la fiche legacy (nom, prénom, matricule, code agent)
 *                    ou le libellé de site ; {@code null} pour un doublon (les fiches suffisent)
 * @param fiches      fiches candidates (legacy) ou fiches du groupe (doublon)
 * @param sites       sites candidats (libellé de site)
 * @param fichesConcernees nombre de fiches touchées par la décision (libellé : fiches qui portent ce libellé)
 */
public record RapprochementFicheDto(
        String id,
        NatureRapprochement nature,
        String collectionObjet,
        String objetId,
        String motif,
        ObjetRapproche objet,
        List<FicheConcernee> fiches,
        List<SiteCandidat> sites,
        int fichesConcernees,
        StatutRapprochement statut,
        DecisionFiche decision,
        Instant creeLe,
        Long version) {

    public record ObjetRapproche(String libelle, String nom, String prenom, String matricule, String agentId) {
    }

    /** {@code compteReserve} : la fiche est reliée à un compte DIRECTION ou ADMIN (décision réservée à DIRECTION). */
    public record FicheConcernee(String id, String matricule, String nom, String prenom, String poste, String departement,
                        String statut, boolean compteReserve) {
    }

    public record SiteCandidat(String id, String code, String nom) {
    }

    public record DecisionFiche(String action, String cibleId, String motif, String auteurNom, Instant le) {
    }
}
