package com.example.Pointage_Cleanic.Enum.comptes;

/**
 * Droits sensibles du CDC §13.1 (lot 1 / 1g, D9), cumulatifs, indépendants des niveaux, cochés un
 * par un et <b>jamais accordés par défaut</b>.
 *
 * <p>{@link #SANTE} n'est pas cochable : c'est la règle fixe des données de santé (CDC §14),
 * visibles par la RH ({@code rh.absences} en lecture) et par la personne concernée seulement. Elle
 * partage le mécanisme de masquage ({@code @Sensible}). {@link #COORDONNEES} aussi (lot 1 / 1d).
 */
public enum DroitSensible {
    SALAIRES("Voir les salaires nominatifs"),
    CA_SITES("Voir le CA et la rentabilité des sites"),
    PRIX_ACHAT("Voir les prix d'achat"),
    EXPORTER("Exporter"),
    VALIDER_EN_DERNIER("Valider en dernier (étape Direction)"),
    SANTE("Données de santé (règle fixe, non cochable)"),
    /**
     * Téléphone et e-mail d'un employé hors de RH (lot 1 / 1d, règle fixe, non cochable) : visibles
     * avec {@code rh.dossierEmploye} en lecture, par la personne, par son supérieur hiérarchique et
     * par un compte {@code terrain.*} dont le périmètre couvre un site de l'employé (décision du 09/12).
     */
    COORDONNEES("Coordonnées du Personnel (règle fixe, non cochable)");

    private final String libelle;

    DroitSensible(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }

    public boolean cochable() {
        return this != SANTE && this != COORDONNEES;
    }
}
