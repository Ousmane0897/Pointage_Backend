package com.example.Pointage_Cleanic.security.masquage;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.security.Sensible;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Décision de masquage des champs {@link Sensible} (lot 1 / 1g, D9), commune à l'affichage
 * (sérialisation JSON), à l'écriture ({@link ProtectionChampsSensibles}) et aux exports.
 *
 * <ul>
 *   <li>aucun utilisateur authentifié (tâche planifiée, outbox) : rien n'est masqué ;</li>
 *   <li>champ {@code @Sensible(SALAIRES)}… : visible si le compte a au moins un des droits cités ;</li>
 *   <li>{@code SANTE} : visible avec {@code rh.absences} en lecture, ou par la personne concernée
 *       (propriété {@code employeId} de l'objet égale à celle du compte) ;</li>
 *   <li>{@code COORDONNEES} (lot 1 / 1d, décision du 09/12) : visibles avec {@code rh.dossierEmploye}
 *       en lecture, par la personne, par son supérieur hiérarchique, ou par un compte qui a un
 *       {@code terrain.*} en lecture et dont le périmètre couvre un site de l'employé (vide = tous) ;
 *       l'objet décrit la personne ({@link CoordonneesPersonne}).</li>
 * </ul>
 */
public final class MasquageSensible {

    private static final Map<Class<?>, Map<String, DroitSensible[]>> CHAMPS = new ConcurrentHashMap<>();

    private final Supplier<Droits> droits;

    public MasquageSensible(Supplier<Droits> droits) {
        this.droits = droits;
    }

    /** Champs sensibles par droit d'une classe (champs hérités compris). */
    public static Map<String, DroitSensible[]> champsSensibles(Class<?> classe) {
        return CHAMPS.computeIfAbsent(classe, c -> {
            Map<String, DroitSensible[]> m = new LinkedHashMap<>();
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                for (Field f : k.getDeclaredFields()) {
                    Sensible s = f.getAnnotation(Sensible.class);
                    if (s != null && s.value().length > 0 && !Modifier.isStatic(f.getModifiers())) {
                        m.putIfAbsent(f.getName(), s.value());
                    }
                }
            }
            return Map.copyOf(m);
        });
    }

    /** Vrai si l'utilisateur courant voit ce champ de cet objet. */
    public boolean visible(Object bean, DroitSensible[] requis) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || a.getName() == null || "anonymousUser".equals(a.getName())) {
            return true;
        }
        Droits d = droits.get();
        if (d == null) {
            return true;
        }
        Optional<DroitsEffectifs> effectifs = d.effectifs();
        if (effectifs.isEmpty()) {
            return false;
        }
        for (DroitSensible r : requis) {
            if (r == DroitSensible.SANTE) {
                if (effectifs.get().a("rh.absences", NiveauDroit.LECTURE) || concerneLeCompte(bean, effectifs.get())) {
                    return true;
                }
            } else if (r == DroitSensible.COORDONNEES) {
                if (coordonneesVisibles(bean, effectifs.get())) {
                    return true;
                }
            } else if (effectifs.get().sensible(r)) {
                return true;
            }
        }
        return false;
    }

    /** Noms des champs sensibles de l'objet que l'utilisateur courant ne voit pas. */
    public List<String> masques(Object bean) {
        if (bean == null) {
            return List.of();
        }
        List<String> l = new ArrayList<>();
        champsSensibles(bean.getClass()).forEach((nom, requis) -> {
            if (!visible(bean, requis)) {
                l.add(nom);
            }
        });
        return l;
    }

    /** Règle fixe des coordonnées : RH, la personne, son supérieur, Terrain dont le périmètre couvre un de ses sites. */
    static boolean coordonneesVisibles(Object bean, DroitsEffectifs d) {
        if (d.a("rh.dossierEmploye", NiveauDroit.LECTURE)) {
            return true;
        }
        if (!(bean instanceof CoordonneesPersonne p)) {
            return false;
        }
        if (d.employeId() != null && (d.employeId().equals(p.personneId()) || d.employeId().equals(p.superieurDeLaPersonne()))) {
            return true;
        }
        if (!d.aDansLeModule("terrain", NiveauDroit.LECTURE)) {
            return false;
        }
        List<String> sites = p.sitesDeLaPersonne();
        return d.siteIds() == null || d.siteIds().isEmpty() || sites.stream().anyMatch(d.siteIds()::contains);
    }

    private static boolean concerneLeCompte(Object bean, DroitsEffectifs d) {
        if (bean == null || d.employeId() == null) {
            return false;
        }
        try {
            BeanWrapperImpl w = new BeanWrapperImpl(bean);
            return w.isReadableProperty("employeId") && d.employeId().equals(w.getPropertyValue("employeId"));
        } catch (RuntimeException e) {
            return false;
        }
    }
}
