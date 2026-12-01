package com.example.Pointage_Cleanic.Enum.comptes;

/**
 * Niveau de droit sur une sous-rubrique (lot 1 / 1g, D9, CDC §13.1), ordonné :
 * {@code AUCUN < LECTURE < SAISIE < VALIDATION < TOUT}. {@code TOUT} ajoute l'annulation des
 * pièces validées et le paramétrage de la sous-rubrique. Une sous-rubrique à {@code AUCUN}
 * disparaît du menu.
 */
public enum NiveauDroit {
    AUCUN, LECTURE, SAISIE, VALIDATION, TOUT;

    public boolean auMoins(NiveauDroit requis) {
        return requis == null || compareTo(requis) >= 0;
    }

    public static NiveauDroit max(NiveauDroit a, NiveauDroit b) {
        if (a == null) {
            return b == null ? AUCUN : b;
        }
        if (b == null) {
            return a;
        }
        return a.compareTo(b) >= 0 ? a : b;
    }
}
