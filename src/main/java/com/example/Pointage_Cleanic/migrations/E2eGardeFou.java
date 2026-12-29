package com.example.Pointage_Cleanic.migrations;

/**
 * Garde-fou commun aux jeux de données des essais de bout en bout (profil {@code e2e}) : ils ne
 * s'appliquent qu'à une base dont le nom <b>se termine</b> par {@value #SUFFIXE} (casse ignorée), par
 * exemple {@code cleanic_e2e}, jamais à la base de développement {@code cleanic} ni à la production,
 * même si le profil était activé par erreur.
 *
 * <p>Depuis 1k (29/12) : un nom qui <i>contient</i> seulement « e2e » ne suffit plus. Une copie de la
 * production nommée {@code cleanic_prod_e2e_copie}, ou un suffixe tiré au hasard qui contient « e2e »,
 * aurait été acceptée.
 */
public final class E2eGardeFou {

    /** Fin obligatoire du nom d'une base d'essai. */
    public static final String SUFFIXE = "_e2e";

    private E2eGardeFou() {
    }

    public static void verifierBase(String nomBase) {
        if (nomBase == null || !nomBase.toLowerCase(java.util.Locale.ROOT).endsWith(SUFFIXE)) {
            throw new IllegalStateException("Profil e2e refusé : la base « " + nomBase
                    + " » n'est pas une base d'essai (son nom doit se terminer par « " + SUFFIXE + " »).");
        }
    }

    public static String exiger(String nomVariable, String valeur) {
        if (valeur == null || valeur.isBlank()) {
            throw new IllegalStateException("Profil e2e : la variable d'environnement "
                    + nomVariable + " est obligatoire (voir docs/tests/e2e.md du front).");
        }
        return valeur;
    }
}
