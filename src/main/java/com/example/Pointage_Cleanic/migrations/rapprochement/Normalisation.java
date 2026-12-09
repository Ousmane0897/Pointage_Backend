package com.example.Pointage_Cleanic.migrations.rapprochement;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normalisation partagée par les migrations de rapprochement (lot 1, conception §3.0 règle 6 ;
 * 1d, décision du 09/12 pour le téléphone). Même règle que {@code ops/mongo/inventaire-identites.js}
 * et que {@code front:shared/text-normalize.util.ts} pour le texte.
 */
public final class Normalisation {

    private Normalisation() {
    }

    /** Minuscules, sans accents, ponctuation remplacée par une espace, espaces réduites ; "" si vide. */
    public static String texte(String v) {
        if (v == null) {
            return "";
        }
        String sansAccents = Normalizer.normalize(v, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return sansAccents.toLowerCase(Locale.ROOT).replace("œ", "oe").replace("æ", "ae")
                .replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Minuscules, sans espaces ; "" si vide ou sans arobase. */
    public static String email(String v) {
        if (v == null) {
            return "";
        }
        String e = v.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return e.contains("@") ? e : "";
    }

    /** État d'un téléphone après normalisation. */
    public enum EtatTelephone { VIDE, NORMALISE, NON_NORMALISABLE }

    /** Téléphone normalisé : {@code valeur} en E.164 si {@code NORMALISE}, sinon {@code null}. */
    public record Telephone(String valeur, EtatTelephone etat) {
    }

    /**
     * Sénégal seulement (décision du 09/12) : chiffres seuls, préfixe {@code 00221} ou {@code 221}
     * (12 chiffres) retiré ; 9 chiffres commençant par 7 ou 3 donnent {@code +221XXXXXXXXX}. Tout autre
     * format est {@code NON_NORMALISABLE} : la valeur d'origine est conservée à part, jamais devinée.
     */
    public static Telephone telephone(String v) {
        if (v == null || v.isBlank()) {
            return new Telephone(null, EtatTelephone.VIDE);
        }
        String chiffres = v.replaceAll("\\D", "");
        if (chiffres.startsWith("00221")) {
            chiffres = chiffres.substring(5);
        } else if (chiffres.startsWith("221") && chiffres.length() == 12) {
            chiffres = chiffres.substring(3);
        }
        if (chiffres.length() == 9 && (chiffres.charAt(0) == '7' || chiffres.charAt(0) == '3')) {
            return new Telephone("+221" + chiffres, EtatTelephone.NORMALISE);
        }
        return new Telephone(null, EtatTelephone.NON_NORMALISABLE);
    }

    /** Clé « nom prénom » normalisée, pour comparer deux identités. */
    public static String nomComplet(String nom, String prenom) {
        return (texte(nom) + " " + texte(prenom)).trim();
    }

    /**
     * Les noms concordent (conception §3.1) : égalité, ou distance de Levenshtein ≤ 2 sur
     * « nom prénom » normalisé ; l'ordre nom / prénom inversé est accepté. Deux noms vides ne
     * concordent pas.
     */
    public static boolean nomsConcordent(String nomA, String prenomA, String nomB, String prenomB) {
        String a = nomComplet(nomA, prenomA);
        String b = nomComplet(nomB, prenomB);
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        String bInverse = nomComplet(prenomB, nomB);
        return levenshtein(a, b) <= 2 || levenshtein(a, bInverse) <= 2;
    }

    static int levenshtein(String a, String b) {
        int[] precedent = new int[b.length() + 1];
        int[] courant = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            precedent[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            courant[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cout = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                courant[j] = Math.min(Math.min(courant[j - 1] + 1, precedent[j] + 1), precedent[j - 1] + cout);
            }
            int[] t = precedent;
            precedent = courant;
            courant = t;
        }
        return precedent[b.length()];
    }

    /** {@code d*****@exemple.sn} : jamais d'adresse en clair dans un rapport. */
    public static String masquerEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        int a = email.indexOf('@');
        if (a <= 1) {
            return "***" + (a >= 0 ? email.substring(a) : "");
        }
        return email.charAt(0) + "*".repeat(a - 1) + email.substring(a).toLowerCase(Locale.ROOT);
    }
}
