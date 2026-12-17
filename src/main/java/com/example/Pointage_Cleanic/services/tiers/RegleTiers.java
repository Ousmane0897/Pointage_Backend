package com.example.Pointage_Cleanic.services.tiers;

import com.example.Pointage_Cleanic.entities.tiers.ContactTiers;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Règles communes des fiches client et fournisseur (lot 1 / 1f) : normalisation du NINEA et de la
 * raison sociale, motif de désactivation, nettoyage des contacts.
 *
 * <p>Rattachement d'un texte à une fiche (conception §3.4, décision du 17/12) : par NINEA s'il
 * désigne une seule fiche, sinon par raison sociale normalisée s'il n'y en a qu'une ; jamais deviné.
 */
public final class RegleTiers {

    public static final int MOTIF_MINIMUM = 10;

    private RegleTiers() {
    }

    /** NINEA : lettres et chiffres seuls, en majuscules ; {@code null} si vide. */
    public static String ninea(String v) {
        if (v == null) {
            return null;
        }
        String n = v.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return n.isEmpty() ? null : n;
    }

    /** Raison sociale normalisée (minuscules, sans accents ni ponctuation) ; "" si vide. */
    public static String raisonSociale(String v) {
        return Normalisation.texte(v);
    }

    public static String obligatoire(String v, String libelle) {
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException(libelle + " obligatoire");
        }
        return v.strip();
    }

    public static String motif(String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        return m;
    }

    public static String vide(String v) {
        return v == null || v.isBlank() ? null : v.strip();
    }

    /** Contacts sans les lignes vides ; un contact a au moins un nom. */
    public static List<ContactTiers> contacts(List<ContactTiers> contacts) {
        List<ContactTiers> l = new ArrayList<>();
        if (contacts == null) {
            return l;
        }
        for (ContactTiers c : contacts) {
            if (c == null || (vide(c.getNom()) == null && vide(c.getTelephone()) == null && vide(c.getEmail()) == null)) {
                continue;
            }
            if (vide(c.getNom()) == null) {
                throw new IllegalArgumentException("Nom du contact obligatoire");
            }
            l.add(ContactTiers.builder().nom(c.getNom().strip()).fonction(vide(c.getFonction()))
                    .telephone(vide(c.getTelephone())).email(vide(c.getEmail())).build());
        }
        return l;
    }
}
