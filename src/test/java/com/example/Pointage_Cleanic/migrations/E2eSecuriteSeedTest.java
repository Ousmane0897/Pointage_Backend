package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.changeunits.C9108E2eSecurite;
import com.mongodb.client.MongoDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Jeu e2e 1k ({@code 9108}) : numéros de sécurité, comptes du second facteur, limites d'envoi relevées
 * et délai de renvoi raccourci ne s'appliquent qu'au profil {@code e2e}, et jamais sur une base qui
 * n'est pas une base d'essai (garde-fou vérifié avant toute écriture).
 */
class E2eSecuriteSeedTest {

    @Test
    void jeu_et_change_unit_reserves_au_profil_e2e() {
        for (Class<?> classe : new Class<?>[] {E2eSecuriteSeed.class, C9108E2eSecurite.class}) {
            Profile profil = classe.getAnnotation(Profile.class);
            assertThat(profil).as(classe.getSimpleName()).isNotNull();
            assertThat(profil.value()).as(classe.getSimpleName()).containsExactly("e2e");
        }
    }

    @Test
    void base_qui_n_est_pas_une_base_d_essai_refusee_avant_toute_ecriture() {
        for (String base : new String[] {"cleanic", "pointage_cleanic", "cleanic_prod_e2e_copie"}) {
            MongoTemplate mongo = mock(MongoTemplate.class);
            MongoDatabase db = mock(MongoDatabase.class);
            when(mongo.getDb()).thenReturn(db);
            when(db.getName()).thenReturn(base);
            PasswordEncoder encodeur = mock(PasswordEncoder.class);
            EcrivainParametresMigration parametres = mock(EcrivainParametresMigration.class);

            E2eSecuriteSeed seed = new E2eSecuriteSeed(mongo, encodeur, parametres, Clock.systemUTC());

            assertThatThrownBy(seed::executer).as(base).hasMessageContaining("n'est pas une base d'essai");
            verify(mongo).getDb();
            verifyNoMoreInteractions(mongo);
            verifyNoInteractions(encodeur, parametres);
        }
    }

    @Test
    void delai_de_renvoi_court_en_e2e_seulement() {
        // La valeur de départ (60 s) est celle du catalogue ; le jeu e2e la ramène à quelques secondes.
        assertThat(E2eSecuriteSeed.DELAI_RENVOI_SECONDES).isBetween(1L, 10L);
    }
}
