package com.example.Pointage_Cleanic.security.droits;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Profil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Revue des profils {@code MIGRE-*} après la bascule (lot 1 / 1g, point d'arrêt 2 du 02/12) :
 * pour un profil migré, le profil standard du CDC §13 le plus proche et ce qui les sépare.
 *
 * <p>Distance = nombre de sous-rubriques de niveau différent + nombre de droits sensibles présents
 * d'un seul côté. À distance égale, le profil qui laisse le moins d'accès en trop au compte migré
 * l'emporte, puis l'ordre alphabétique. Seuls comptent les profils qui partagent au moins une
 * sous-rubrique ouverte avec le profil migré : un profil sans droit réglable aujourd'hui
 * (Comptable, Commercial : modules à venir) n'est jamais « le plus proche » par défaut.
 * Calcul pur, sans base : les profils standard sont passés en argument.
 */
public final class ProfilStandardLePlusProche {

    /** Exclus de la comparaison : ce ne sont pas des cibles de remplacement d'un compte ordinaire. */
    public static final Set<String> EXCLUS = Set.of(Profil.DIRECTION, Profil.ADMIN);

    private ProfilStandardLePlusProche() {
    }

    /**
     * @param enTrop           sous-rubriques où le profil migré dépasse le standard (« migré → standard »)
     * @param enMoins          sous-rubriques où le standard dépasse le profil migré
     * @param sensiblesEnTrop  droits sensibles du migré absents du standard (accès trop larges)
     * @param sensiblesEnMoins droits sensibles du standard absents du migré
     */
    public record Proximite(String code, String libelle, int distance,
                            Map<String, String> enTrop, Map<String, String> enMoins,
                            Set<DroitSensible> sensiblesEnTrop, Set<DroitSensible> sensiblesEnMoins) {
    }

    /** Profil standard le plus proche, ou {@code null} si aucun ne partage de sous-rubrique. */
    public static Proximite pour(Profil migre, List<Profil> standards) {
        List<Proximite> candidats = new ArrayList<>();
        for (Profil s : standards) {
            if (s.getCode() != null && !EXCLUS.contains(s.getCode()) && partage(migre, s)) {
                candidats.add(comparer(migre, s));
            }
        }
        return candidats.stream()
                .min(Comparator.comparingInt(Proximite::distance)
                        .thenComparingInt(p -> p.enTrop().size() + p.sensiblesEnTrop().size())
                        .thenComparing(Proximite::code))
                .orElse(null);
    }

    public static Proximite comparer(Profil migre, Profil standard) {
        Map<String, NiveauDroit> a = migre.droitsParCle();
        Map<String, NiveauDroit> b = standard.droitsParCle();
        Set<String> cles = new TreeSet<>(a.keySet());
        cles.addAll(b.keySet());
        Map<String, String> enTrop = new TreeMap<>();
        Map<String, String> enMoins = new TreeMap<>();
        for (String cle : cles) {
            NiveauDroit na = a.getOrDefault(cle, NiveauDroit.AUCUN);
            NiveauDroit nb = b.getOrDefault(cle, NiveauDroit.AUCUN);
            if (na.compareTo(nb) > 0) {
                enTrop.put(cle, na + " → " + nb);
            } else if (na.compareTo(nb) < 0) {
                enMoins.put(cle, na + " → " + nb);
            }
        }
        Set<DroitSensible> sa = copie(migre.getDroitsSensibles());
        Set<DroitSensible> sb = copie(standard.getDroitsSensibles());
        Set<DroitSensible> sensiblesEnTrop = copie(sa);
        sensiblesEnTrop.removeAll(sb);
        Set<DroitSensible> sensiblesEnMoins = copie(sb);
        sensiblesEnMoins.removeAll(sa);
        int distance = enTrop.size() + enMoins.size() + sensiblesEnTrop.size() + sensiblesEnMoins.size();
        return new Proximite(standard.getCode(), standard.getLibelle(), distance, enTrop, enMoins,
                sensiblesEnTrop, sensiblesEnMoins);
    }

    private static boolean partage(Profil a, Profil b) {
        Set<String> communes = new TreeSet<>(a.droitsParCle().keySet());
        communes.retainAll(b.droitsParCle().keySet());
        return !communes.isEmpty();
    }

    private static Set<DroitSensible> copie(Set<DroitSensible> s) {
        return s == null || s.isEmpty() ? EnumSet.noneOf(DroitSensible.class) : EnumSet.copyOf(s);
    }
}
