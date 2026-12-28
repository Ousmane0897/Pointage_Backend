package com.example.Pointage_Cleanic.Enum.rapprochements;

/** Ce qu'un cas en attente demande de rapprocher (lot 1 / 1d). */
public enum NatureRapprochement {
    /** Compte sans fiche du Personnel (rapport 0025, migration 0034) : écran Paramètres et accès. */
    COMPTE,
    /** Fiche legacy ({@code employes_complet}, {@code employes}) sans lien sûr (migration 0032). */
    FICHE_LEGACY,
    /** Deux fiches du Personnel qui semblent désigner la même personne (migration 0031). */
    DOUBLON_FICHE,
    /** Libellé de site d'une affectation RH sans site unique (migration 0030). */
    SITE_LIBELLE,
    /**
     * Famille d'un article à poser ou à revoir (migration 0040, lot 1 / 1e) : type inconnu, ou
     * reclassement proposé vers les emballages ou le matériel. Écran « Cas à trancher » du catalogue.
     */
    ARTICLE_FAMILLE,
    /**
     * Produit de l'ancien catalogue ({@code produits}) sans article unique (migration 0041, lot 1 /
     * 1e) : orphelin ou ambigu. Écran « Cas à trancher » du catalogue.
     */
    ARTICLE_LEGACY,
    /**
     * Matière première sans article (migration 0043, lot 1 / 1e) : unité divergente, conflit de code
     * ou plusieurs articles candidats. Écran « Cas à trancher » du catalogue.
     */
    ARTICLE_MP,
    /**
     * Produit phytosanitaire sans article (migration 0044, lot 1 / 1e) : conflit de code ou plusieurs
     * articles candidats. Écran « Cas à trancher » du catalogue.
     */
    ARTICLE_PHYTO,
    /**
     * Groupe d'unités du parc matériel (même type, même nom normalisé) à rattacher à un article
     * (migration 0045, lot 1 / 1e) : rien n'est automatique ; CREER un article pour le groupe ou LIER
     * à un article MATERIEL. Écran « Cas à trancher » du catalogue.
     */
    ARTICLE_MATERIEL,
    /**
     * Fiche client reprise du texte (migration 0049, lot 1 / 1f) proche d'une autre ({@code TIERS_PROCHE},
     * non bloquant) : LIER (fusion dans la fiche choisie) ou DISTINCTS. Écran « Cas à trancher » du Commercial.
     */
    CLIENT_TEXTE,
    /**
     * Fiche fournisseur reprise du texte (migration 0050, lot 1 / 1f) proche d'une autre
     * ({@code TIERS_PROCHE}), ou article dont le fournisseur diffère de celui de sa matière première ou
     * de son produit phyto ({@code FOURNISSEUR_DIVERGENT}) ; non bloquants. Écran « Cas à trancher » des Finances.
     */
    FOURNISSEUR_TEXTE,
    /**
     * Champ de paie personnel d'une grille des salaires ({@code paieOrigine} : n° IPRES ou CSS, RIB,
     * banque), mis de côté par la 0051 (migration 0052, lot 1 / 1f) : rien n'est recopié sans décision.
     * IPRES/CSS : EMPLOYEUR ou IGNORER ; RIB/banque : EMPLOYE (un seul employé actif rattaché) ou
     * IGNORER. Écran « Cas à trancher » de la grille des salaires.
     */
    GRILLE_CHAMP_PAIE,
    /**
     * Fichier repris dans GridFS par la migration 0055 (lot 1 / 1i) dont le contenu est à vérifier
     * ({@code TYPE_INCONNU}, {@code TYPE_NON_ADMIS}, {@code TYPE_DIVERGENT}, {@code TROP_VOLUMINEUX}) ;
     * non bloquant : le fichier est copié et servi. CONSERVER ou RETIRER (sauf {@code TROP_VOLUMINEUX} :
     * CONSERVER seulement). Écran commun « Fichiers à vérifier ».
     */
    FICHIER_A_VERIFIER
}
