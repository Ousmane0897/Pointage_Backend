package com.example.Pointage_Cleanic.Enum.fichiers;

/**
 * Objet auquel un fichier appartient (lot 1 / 1i, D12). Le droit de lire ou de déposer un fichier se
 * déduit de son propriétaire ({@code ControleAccesFichier}), jamais du fichier lui-même.
 */
public enum TypeProprietaireFichier {
    /** Fiche du Personnel ({@code dossiers_employes}) : photo, autres pièces. */
    DOSSIER_EMPLOYE,
    /** Contrat de travail ({@code contrats}). */
    CONTRAT_RH,
    /** Document RH ({@code documents_employes}) : pièce d'identité, diplôme, visite médicale… */
    DOCUMENT_EMPLOYE,
    /** Absence ({@code rh_absences}) : justificatif, donnée de santé. */
    ABSENCE,
    /** Sanction ({@code sanctions}) : constat, photo ou rapport (CDC §5.10). */
    SANCTION,
    /** Article du catalogue ({@code articles}) : photo, fiche technique, autres pièces. */
    ARTICLE,
    /** Matière première ({@code production_chimie_matieres_premieres}) : fiche de données de sécurité. */
    MATIERE_PREMIERE,
    /** Contrôle qualité Chimie ({@code production_chimie_controles_qualite}) : photos. */
    CONTROLE_CHIMIE,
    /** Contrôle qualité Terrain ({@code terrain_controles}) : photos. */
    CONTROLE_TERRAIN,
    /** Fiche d'intervention ({@code terrain_interventions}) : photos et signature du client. */
    INTERVENTION,
    /** Site client ({@code sites_clients}) : cahier des charges. */
    SITE_CLIENT
}
