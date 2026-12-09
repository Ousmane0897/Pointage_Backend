package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Amorçage du premier compte Direction (lot 0 C3, réécrit en 1g) : mot de passe initial lu dans
 * l'environnement, jamais de valeur par défaut, changement exigé ; rien si un compte DIRECTION
 * actif existe ; en prod, une variable absente refuse le démarrage ({@code SecretsRequisVerificateur}).
 */
class AmorcageSuperadminTest {

    private static final String EMAIL = "admin@exemple.test";

    private final CompteRepository comptes = mock(CompteRepository.class);
    private final ProfilRepository profils = mock(ProfilRepository.class);
    private final ServiceDroits serviceDroits = mock(ServiceDroits.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final MockEnvironment environnement = new MockEnvironment();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneId.of("Africa/Dakar"));
    private final AmorcageSuperadmin amorcage =
            new AmorcageSuperadmin(comptes, profils, serviceDroits, encoder, environnement, clock);

    @BeforeEach
    void profils() {
        when(profils.findByCode(Profil.DIRECTION)).thenReturn(Optional.of(Profil.builder().id("p-dir").code(Profil.DIRECTION).build()));
        when(profils.findByCode(Profil.ADMIN)).thenReturn(Optional.of(Profil.builder().id("p-adm").code(Profil.ADMIN).build()));
        when(comptes.findByProfilIdsContainingAndActifTrue("p-dir")).thenReturn(List.of());
        environnement.setProperty("SUPERADMIN_EMAIL", " Admin@Exemple.test ");
    }

    @Test
    void sans_mot_de_passe_aucun_compte_cree() {
        amorcage.seedSuperadmin();

        verify(comptes, never()).save(any());
        verify(encoder, never()).encode(any());
    }

    @Test
    void sans_adresse_aucun_compte_cree() {
        environnement.setProperty("SUPERADMIN_EMAIL", "");
        environnement.setProperty("SUPERADMIN_INITIAL_PASSWORD", "valeur-factice");

        amorcage.seedSuperadmin();

        verify(comptes, never()).save(any());
    }

    @Test
    void avec_variables_compte_direction_et_admin_avec_changement_obligatoire() {
        environnement.setProperty("SUPERADMIN_INITIAL_PASSWORD", "valeur-factice");
        when(comptes.findByIdentifiantsEmail(EMAIL)).thenReturn(Optional.empty());
        when(encoder.encode("valeur-factice")).thenReturn("HASH");

        amorcage.seedSuperadmin();

        ArgumentCaptor<Compte> captor = ArgumentCaptor.forClass(Compte.class);
        verify(comptes).save(captor.capture());
        assertThat(captor.getValue().email()).isEqualTo(EMAIL);
        assertThat(captor.getValue().getMotDePasseHash()).isEqualTo("HASH");
        assertThat(captor.getValue().getProfilIds()).containsExactly("p-dir", "p-adm");
        assertThat(captor.getValue().isMustChangePassword()).isTrue();
        assertThat(captor.getValue().isActif()).isTrue();
    }

    @Test
    void direction_active_existante_rien_n_est_fait() {
        environnement.setProperty("SUPERADMIN_INITIAL_PASSWORD", "valeur-factice");
        when(comptes.findByProfilIdsContainingAndActifTrue("p-dir"))
                .thenReturn(List.of(Compte.builder().id("c1").actif(true).build()));

        amorcage.seedSuperadmin();

        verify(comptes, never()).save(any());
    }

    @Test
    void en_prod_sans_variable_le_demarrage_est_refuse() {
        environnement.setActiveProfiles("prod");

        assertThatThrownBy(amorcage::seedSuperadmin)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SUPERADMIN_INITIAL_PASSWORD")
                .hasMessageNotContaining("valeur");
    }
}
