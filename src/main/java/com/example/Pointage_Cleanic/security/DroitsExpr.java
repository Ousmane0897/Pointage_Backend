package com.example.Pointage_Cleanic.security;

/**
 * Expressions {@code @PreAuthorize} partagées par plusieurs contrôleurs (voir {@link Droits}).
 */
public final class DroitsExpr {

    private DroitsExpr() {
    }

    /**
     * Référentiel en lecture multi-modules : listes d'employés, de sites… consultées par les
     * sélecteurs de plusieurs modules (Terrain, Stock, Chimie, tableau de bord). Tout compte
     * qui a au moins un drapeau d'un module consommateur peut lire.
     */
    public static final String REFERENTIEL =
            "@droits.peutUnParmi('rh.*', 'terrain.*', 'stock.*', 'productionChimie.*', 'dashboard')";

    /**
     * Référentiel employé en lecture (lot 1 / 1d, D8) : {@code referentiels.employes} (LECTURE
     * accordée aux responsables de module, CDC §13) ou toute sous-rubrique d'un module consommateur.
     */
    public static final String REFERENTIEL_EMPLOYES =
            "@droits.peutUnParmi('referentiels.employes', 'rh.*', 'terrain.*', 'stock.*', 'productionChimie.*', 'dashboard')";

    /** Référentiel site en lecture ({@code referentiels.sites}), mêmes modules lecteurs que le référentiel employé. */
    public static final String REFERENTIEL_SITES =
            "@droits.peutUnParmi('referentiels.sites', 'rh.*', 'terrain.*', 'stock.*', 'productionChimie.*', 'dashboard')";

    /**
     * Référentiel article en lecture (lot 1 / 1e, D8) : {@code referentiels.articles} ou toute
     * sous-rubrique d'un module qui choisit des articles (Stock, Chimie, Terrain), ou le tableau de bord.
     */
    public static final String REFERENTIEL_ARTICLES =
            "@droits.peutUnParmi('referentiels.articles', 'stock.*', 'productionChimie.*', 'terrain.*', 'dashboard')";

    /**
     * Référentiel client en lecture (lot 1 / 1f, D8) : {@code referentiels.clients} ou toute
     * sous-rubrique d'un module qui choisit un client (Commercial, Terrain pour la fiche site, Stock pour
     * le bon de sortie et le chantier), ou le tableau de bord.
     */
    public static final String REFERENTIEL_CLIENTS =
            "@droits.peutUnParmi('referentiels.clients', 'commercial.*', 'terrain.*', 'stock.*', 'dashboard')";

    /**
     * Référentiel fournisseur en lecture (lot 1 / 1f, D8) : {@code referentiels.fournisseurs} ou toute
     * sous-rubrique d'un module qui choisit un fournisseur (Finances, Stock, Chimie, Terrain pour le
     * phyto), ou le tableau de bord.
     */
    public static final String REFERENTIEL_FOURNISSEURS =
            "@droits.peutUnParmi('referentiels.fournisseurs', 'finances.*', 'stock.*', 'productionChimie.*', 'terrain.*', 'dashboard')";

    /**
     * Saisie des paramètres datés et des listes de choix (lot 1 / 1c, D7). Branché en 1g sur le
     * droit {@code parametres.seuils} au niveau SAISIE (profil ADMIN ; Q2 tranchée le 01/12 : la
     * Directrice Générale, ou le compte à qui elle attribue ADMIN). Fin de la garde super-admin.
     */
    public static final String PARAMETRES_SAISIE = "@droits.peut('parametres.seuils', 'SAISIE')";

    /**
     * Annulation d'une version de paramètre, clôture d'un élément de liste (décisions de
     * paramétrage, niveau TOUT explicite, décision C5).
     */
    public static final String PARAMETRES_DECISION = "@droits.peut('parametres.seuils', 'TOUT')";

    /** Vues superviseur des pointages kiosque (aujourd'hui, historique, exports). */
    public static final String POINTAGES_SUPERVISION =
            "@droits.peutUnParmi('terrain.pointage', 'rh.pointageCentralise', 'dashboard')";
}
