package com.example.Pointage_Cleanic.migrations.rapprochement;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Clés de comptage des rapports de migration (lot 1 / 1d, B10, consigne du 10/12) : jamais de point
 * ni de {@code $}, qui en feraient un chemin dans les requêtes et les mises à jour MongoDB.
 */
class RapportMigrationContenuTest {

    @Test
    void une_cle_avec_un_point_ou_un_dollar_est_refusee() {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        assertThatThrownBy(() -> c.compter("libelles.regleSure")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> c.fixer("$set", 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> c.ajouter(" ", 1)).isInstanceOf(IllegalArgumentException.class);
        c.compter("libellesRegleSure").compter("libellesRegleSure");
        assertThat(c.comptages()).containsEntry("libellesRegleSure", 2);
    }

    @Test
    void cle_composee_en_camel_case() {
        assertThat(RapportMigration.Contenu.cle("fichesEnDoublon", "DOUBLON_NOM_NAISSANCE"))
                .isEqualTo("fichesEnDoublonDoublonNomNaissance");
        assertThat(RapportMigration.Contenu.cle("fichesEnDoublon", "TELEPHONE_EN_DOUBLE"))
                .isEqualTo("fichesEnDoublonTelephoneEnDouble");
    }
}
