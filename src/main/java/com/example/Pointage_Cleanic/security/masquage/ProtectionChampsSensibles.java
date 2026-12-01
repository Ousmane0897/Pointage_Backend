package com.example.Pointage_Cleanic.security.masquage;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.exception.ChampSensibleException;
import com.example.Pointage_Cleanic.security.Droits;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

/**
 * Masquage <b>en écriture</b> des champs {@code @Sensible} (lot 1 / 1g, décision C2) : un compte
 * qui ne voit pas un champ ne peut ni le modifier ni l'effacer.
 *
 * <ul>
 *   <li>valeur <b>absente</b> ({@code null}, ou {@code 0} pour un nombre primitif, que le front ne
 *       peut distinguer d'une absence) : la valeur en base est conservée ;</li>
 *   <li>valeur <b>envoyée</b> différente de la valeur en base (ou toute valeur à la création) :
 *       403 {@code CHAMP_SENSIBLE}.</li>
 * </ul>
 * À appeler dans le service, avant la copie du DTO vers l'entité ({@code existant} : l'entité
 * relue, {@code null} pour une création ; les champs portent le même nom).
 */
@Component
public class ProtectionChampsSensibles {

    private final MasquageSensible masquage;

    public ProtectionChampsSensibles(ObjectProvider<Droits> droits) {
        this.masquage = new MasquageSensible(droits::getIfAvailable);
    }

    public void proteger(Object entrant, Object existant) {
        if (entrant == null) {
            return;
        }
        Map<String, DroitSensible[]> champs = MasquageSensible.champsSensibles(entrant.getClass());
        if (champs.isEmpty()) {
            return;
        }
        BeanWrapperImpl in = new BeanWrapperImpl(entrant);
        BeanWrapperImpl base = existant == null ? null : new BeanWrapperImpl(existant);
        for (Map.Entry<String, DroitSensible[]> e : champs.entrySet()) {
            String nom = e.getKey();
            if (masquage.visible(existant != null ? existant : entrant, e.getValue()) || !in.isReadableProperty(nom)) {
                continue;
            }
            Object valeur = in.getPropertyValue(nom);
            Object enBase = base != null && base.isReadableProperty(nom) ? base.getPropertyValue(nom) : null;
            if (absente(valeur, in.getPropertyType(nom))) {
                if (enBase != null && in.isWritableProperty(nom)) {
                    in.setPropertyValue(nom, enBase);
                }
                continue;
            }
            if (!Objects.equals(valeur, enBase)) {
                throw new ChampSensibleException(nom);
            }
        }
    }

    /** Vérifie un droit sensible pour une écriture dédiée (ex. PATCH du prix de vente). */
    public void exiger(Object cible, DroitSensible droit, String champ) {
        if (!masquage.visible(cible, new DroitSensible[]{droit})) {
            throw new ChampSensibleException(champ);
        }
    }

    private static boolean absente(Object valeur, Class<?> type) {
        if (valeur == null) {
            return true;
        }
        return type != null && type.isPrimitive() && valeur instanceof Number n && n.doubleValue() == 0d;
    }
}
