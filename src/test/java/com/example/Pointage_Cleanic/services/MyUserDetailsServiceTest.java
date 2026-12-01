package com.example.Pointage_Cleanic.services;

import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pont Spring Security ↔ comptes (lot 1 / 1g) : identifiant normalisé, empreinte du mot de passe,
 * compte inactif rendu avec {@code enabled = false} (désactivé, expiré, sorti).
 */
class MyUserDetailsServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneId.of("Africa/Dakar"));
    private final CompteRepository comptes = mock(CompteRepository.class);
    private final MyUserDetailsService service = new MyUserDetailsService(comptes, CLOCK);

    private Compte compte(boolean actif) {
        return Compte.builder().id("c1").type(TypeCompte.INTERNE)
                .identifiants(new Compte.Identifiants("test@test.com", null))
                .motDePasseHash("HASH").actif(actif).build();
    }

    @Test
    void identifiant_vide_refuse() {
        assertThatThrownBy(() -> service.loadUserByUsername(null)).isInstanceOf(UsernameNotFoundException.class);
        assertThatThrownBy(() -> service.loadUserByUsername("  ")).isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void compte_inconnu_refuse() {
        when(comptes.findByIdentifiantsEmail("x@test.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.loadUserByUsername("X@test.com ")).isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void compte_actif_identifiant_normalise_et_empreinte() {
        when(comptes.findByIdentifiantsEmail("test@test.com")).thenReturn(Optional.of(compte(true)));

        UserDetails u = service.loadUserByUsername(" Test@Test.com ");

        assertThat(u.getUsername()).isEqualTo("test@test.com");
        assertThat(u.getPassword()).isEqualTo("HASH");
        assertThat(u.isEnabled()).isTrue();
    }

    @Test
    void compte_desactive_rendu_inactif() {
        when(comptes.findByIdentifiantsEmail("test@test.com")).thenReturn(Optional.of(compte(false)));
        assertThat(service.loadUserByUsername("test@test.com").isEnabled()).isFalse();
    }

    @Test
    void acces_externe_expire_rendu_inactif() {
        Compte c = compte(true);
        c.setType(TypeCompte.EXTERNE);
        c.setDateExpiration(LocalDate.of(2026, 11, 30));
        when(comptes.findByIdentifiantsEmail("test@test.com")).thenReturn(Optional.of(c));
        assertThat(service.loadUserByUsername("test@test.com").isEnabled()).isFalse();
    }

    @Test
    void sortie_programmee_atteinte_rendu_inactif() {
        Compte c = compte(true);
        c.setDesactivationProgrammeeLe(LocalDate.of(2026, 12, 1));
        when(comptes.findByIdentifiantsEmail("test@test.com")).thenReturn(Optional.of(c));
        assertThat(service.loadUserByUsername("test@test.com").isEnabled()).isFalse();
    }
}
