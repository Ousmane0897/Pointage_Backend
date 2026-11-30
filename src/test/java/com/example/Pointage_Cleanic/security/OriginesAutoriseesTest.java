package com.example.Pointage_Cleanic.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Origines du CORS lues dans {@code APP_CORS_ORIGINES} (lot 1 / 1c, D16). */
class OriginesAutoriseesTest {

    @Test
    void liste_separee_par_des_virgules() {
        assertThat(new OriginesAutorisees(" https://app.exemple.test , https://www.exemple.test,").motifs())
                .containsExactly("https://app.exemple.test", "https://www.exemple.test");
    }

    @Test
    void variable_vide_origines_locales_seulement() {
        assertThat(new OriginesAutorisees("").motifs()).isEqualTo(OriginesAutorisees.LOCALES);
        assertThat(new OriginesAutorisees(null).motifs()).isEqualTo(OriginesAutorisees.LOCALES);
    }

    @Test
    void joker_global_ou_de_domaine_refuse() {
        assertThatThrownBy(() -> new OriginesAutorisees("*")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new OriginesAutorisees("https://*.ngrok-free.dev"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new OriginesAutorisees("app.exemple.test")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new OriginesAutorisees("https://app.exemple.test/chemin"))
                .isInstanceOf(IllegalStateException.class);
    }
}
