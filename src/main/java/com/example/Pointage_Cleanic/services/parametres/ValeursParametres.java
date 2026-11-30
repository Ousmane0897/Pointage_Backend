package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.exception.ParametreException;

import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Contrôle et normalisation d'une valeur selon son entrée du catalogue (lot 1 / 1c). Pur, sans
 * état : appelé à la saisie (API), par l'écrivain des migrations et sur les défauts du catalogue.
 */
public final class ValeursParametres {

    static final int LONGUEUR_TEXTE_MAX = 500;

    private ValeursParametres() {
    }

    /**
     * Valeur normalisée (Long, Double, String, Boolean, List, Map) ; 422 {@code PARAMETRE_INVALIDE}
     * si elle ne respecte pas le type ou les bornes.
     */
    public static Object normaliser(DefinitionParametre d, Object brute) {
        if (brute == null) {
            throw invalide(d, "valeur absente");
        }
        Object v = switch (d.type()) {
            case ENTIER -> entier(d, brute);
            case DECIMAL -> decimal(d, brute);
            case DUREE -> duree(d, brute);
            case BOOLEEN -> booleen(d, brute);
            case TEXTE -> texte(d, brute);
            case ENUM -> enumeration(d, brute);
            case BAREME -> bareme(d, brute);
            case JSON -> objet(d, brute);
        };
        if (d.controle() != null) {
            try {
                d.controle().accept(v);
            } catch (IllegalArgumentException e) {
                throw invalide(d, e.getMessage());
            }
        }
        return v;
    }

    private static Long entier(DefinitionParametre d, Object b) {
        double x = nombre(d, b);
        if (x != Math.rint(x)) {
            throw invalide(d, "un nombre entier est attendu");
        }
        bornes(d, x);
        return (long) x;
    }

    private static Double decimal(DefinitionParametre d, Object b) {
        double x = nombre(d, b);
        bornes(d, x);
        return x;
    }

    private static double nombre(DefinitionParametre d, Object b) {
        if (b instanceof Number n) {
            double x = n.doubleValue();
            if (Double.isNaN(x) || Double.isInfinite(x)) {
                throw invalide(d, "nombre invalide");
            }
            return x;
        }
        if (b instanceof String s) {
            try {
                return nombre(d, Double.parseDouble(s.trim().replace(',', '.')));
            } catch (NumberFormatException e) {
                throw invalide(d, "un nombre est attendu");
            }
        }
        throw invalide(d, "un nombre est attendu");
    }

    private static void bornes(DefinitionParametre d, double x) {
        if (d.min() != null && x < d.min()) {
            throw invalide(d, "la valeur doit être au moins " + affiche(d.min()));
        }
        if (d.max() != null && x > d.max()) {
            throw invalide(d, "la valeur doit être au plus " + affiche(d.max()));
        }
    }

    private static String duree(DefinitionParametre d, Object b) {
        if (!(b instanceof String s)) {
            throw invalide(d, "une durée ISO 8601 est attendue (P6M, P90D…)");
        }
        try {
            Period p = Period.parse(s.trim().toUpperCase(java.util.Locale.ROOT));
            if (p.isNegative() || p.isZero()) {
                throw invalide(d, "la durée doit être positive");
            }
            return p.toString();
        } catch (DateTimeParseException e) {
            throw invalide(d, "une durée ISO 8601 est attendue (P6M, P90D…)");
        }
    }

    private static Boolean booleen(DefinitionParametre d, Object b) {
        if (b instanceof Boolean x) {
            return x;
        }
        if (b instanceof String s && (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false"))) {
            return Boolean.parseBoolean(s);
        }
        throw invalide(d, "vrai ou faux est attendu");
    }

    private static String texte(DefinitionParametre d, Object b) {
        if (!(b instanceof String s)) {
            throw invalide(d, "un texte est attendu");
        }
        String t = s.strip();
        if (t.length() > LONGUEUR_TEXTE_MAX) {
            throw invalide(d, "texte limité à " + LONGUEUR_TEXTE_MAX + " caractères");
        }
        return t;
    }

    private static String enumeration(DefinitionParametre d, Object b) {
        if (!(b instanceof String s) || !d.valeursPermises().contains(s.trim())) {
            throw invalide(d, "valeur attendue parmi " + d.valeursPermises());
        }
        return s.trim();
    }

    private static List<Object> bareme(DefinitionParametre d, Object b) {
        if (!(b instanceof List<?> l)) {
            throw invalide(d, "une liste de tranches est attendue");
        }
        List<Object> copie = new ArrayList<>();
        for (Object e : l) {
            if (!(e instanceof Map<?, ?>)) {
                throw invalide(d, "chaque tranche doit être un objet");
            }
            copie.add(copieMap((Map<?, ?>) e));
        }
        return copie;
    }

    private static Map<String, Object> objet(DefinitionParametre d, Object b) {
        if (!(b instanceof Map<?, ?> m)) {
            throw invalide(d, "un objet est attendu");
        }
        return copieMap(m);
    }

    private static Map<String, Object> copieMap(Map<?, ?> m) {
        Map<String, Object> c = new LinkedHashMap<>();
        m.forEach((k, v) -> c.put(String.valueOf(k), v));
        return c;
    }

    private static String affiche(double x) {
        return x == Math.rint(x) ? String.valueOf((long) x) : String.valueOf(x);
    }

    private static ParametreException invalide(DefinitionParametre d, String raison) {
        return ParametreException.invalide(d.libelle() + " (" + d.cle() + ") : " + raison + ".");
    }
}
