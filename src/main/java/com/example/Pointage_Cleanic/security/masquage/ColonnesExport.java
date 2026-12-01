package com.example.Pointage_Cleanic.security.masquage;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.Droits;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Colonnes sensibles des exports générés par le serveur (Excel, PDF) : elles suivent les mêmes
 * règles de masquage que les écrans (lot 1 / 1g, décision C7). Une colonne d'un champ
 * {@code @Sensible} que le compte ne voit pas est laissée <b>vide</b> ; son en-tête reste, pour
 * que la mise en page ne change pas d'un compte à l'autre. Les exports faits par le front partent
 * des réponses JSON, déjà masquées.
 */
@Component
public class ColonnesExport {

    private final MasquageSensible masquage;

    public ColonnesExport(ObjectProvider<Droits> droits) {
        this.masquage = new MasquageSensible(droits::getIfAvailable);
    }

    /** Vrai si la colonne du champ {@code champ} de {@code classe} est visible du compte courant. */
    public boolean visible(Class<?> classe, String champ) {
        DroitSensible[] requis = MasquageSensible.champsSensibles(classe).get(champ);
        return requis == null || masquage.visible(null, requis);
    }

    /** Valeur à écrire : elle-même si la colonne est visible, sinon {@code null} (cellule vide). */
    public <T> T valeur(Class<?> classe, String champ, T valeur) {
        return visible(classe, champ) ? valeur : null;
    }
}
