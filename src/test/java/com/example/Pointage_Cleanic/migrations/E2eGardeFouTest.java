package com.example.Pointage_Cleanic.migrations;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Garde-fou des jeux e2e, sans démarrer l'application : une base de développement ou de production
 * est refusée, même si son nom contient « e2e » ; seule une base dont le nom se termine par
 * {@code _e2e} est acceptée.
 */
class E2eGardeFouTest {

    @Test
    void refuse_les_bases_qui_ne_sont_pas_des_bases_d_essai() {
        for (String base : new String[] {"cleanic", "pointage_cleanic", "cleanic_12345678",
                "cleanic_prod_e2e_copie", "cleanic_e2e_ab12", "cleanic_3e2e91ab", "cleanic_e2e.bak", "e2e", "", null}) {
            assertThatThrownBy(() -> E2eGardeFou.verifierBase(base))
                    .as(String.valueOf(base))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("n'est pas une base d'essai");
        }
    }

    @Test
    void accepte_une_base_d_essai() {
        assertThatCode(() -> E2eGardeFou.verifierBase("cleanic_e2e")).doesNotThrowAnyException();
        assertThatCode(() -> E2eGardeFou.verifierBase("CLEANIC_ESSAI_E2E")).doesNotThrowAnyException();
    }
}
