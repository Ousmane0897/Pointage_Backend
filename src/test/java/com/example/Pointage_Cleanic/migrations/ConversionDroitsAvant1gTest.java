package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import org.bson.Document;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Conversion des drapeaux d'avant 1g : cas de la grille des salaires (lot 1 / 1f). Le DELETE de la
 * grille, ouvert à tout porteur du drapeau, est remplacé par la désactivation (TOUT) : le drapeau
 * donne TOUT, comme {@code rh.calculBulletin}, pour que le compte garde sa décision.
 */
class ConversionDroitsAvant1gTest {

    private static final CatalogueDroits CATALOGUE = new CatalogueDroits();

    @Test
    void drapeau_grille_salariale_donne_tout_comme_le_calcul_du_bulletin() {
        Document modules = new Document("rh", new Document("grilleSalariale", true).append("calculBulletin", true));

        ConversionDroitsAvant1g.Resultat r = ConversionDroitsAvant1g.convertir("EXPLOITATION", modules, CATALOGUE);

        assertThat(r.niveaux()).containsEntry("rh.grilleSalariale", NiveauDroit.TOUT)
                .containsEntry("rh.calculBulletin", NiveauDroit.TOUT);
        assertThat(r.sensibles()).contains(DroitSensible.SALAIRES);
    }

    @Test
    void drapeau_grille_seul_sans_role_donne_tout() {
        Document modules = new Document("rh", new Document("grilleSalariale", true));

        ConversionDroitsAvant1g.Resultat r = ConversionDroitsAvant1g.convertir(null, modules, CATALOGUE);

        assertThat(r.niveaux()).containsEntry("rh.grilleSalariale", NiveauDroit.TOUT);
        assertThat(ConversionDroitsAvant1g.niveauDuDrapeau("rh.grilleSalariale", CATALOGUE)).isEqualTo(NiveauDroit.TOUT);
    }

    @Test
    void autre_drapeau_rh_reste_en_saisie() {
        Document modules = new Document("rh", new Document("conges", true));

        ConversionDroitsAvant1g.Resultat r = ConversionDroitsAvant1g.convertir(null, modules, CATALOGUE);

        assertThat(r.niveaux()).containsEntry("rh.conges", NiveauDroit.SAISIE).doesNotContainKey("rh.grilleSalariale");
    }
}
