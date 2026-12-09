package com.example.Pointage_Cleanic.services;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Pont entre Spring Security et les comptes (lot 1 / 1g, D9 : collection {@code comptes}, qui
 * remplace {@code login} et {@code utilisateur}).
 *
 * <p>Un compte inactif (désactivé, expiré, sorti) est renvoyé avec {@code enabled = false} au lieu
 * de lever une exception : la connexion vérifie d'abord le mot de passe, puis l'état du compte
 * ({@code SecurityConfig}), pour qu'une saisie au hasard n'apprenne rien sur un compte ; le filtre
 * JWT répond 403 {@code COMPTE_DESACTIVE}.
 */
@Service
@RequiredArgsConstructor
public class MyUserDetailsService implements UserDetailsService {

    private final CompteRepository compteRepository;
    private final Clock clock;

    @Override
    public UserDetails loadUserByUsername(String identifiant) throws UsernameNotFoundException {
        String email = Compte.normaliserEmail(identifiant);
        if (email == null || email.isBlank()) {
            throw new UsernameNotFoundException("Identifiant vide");
        }
        Compte compte = compteRepository.findByIdentifiantsEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Aucun compte pour cet identifiant"));
        boolean actif = ServiceDroits.estActif(compte, LocalDate.now(clock));
        String hash = compte.getMotDePasseHash() == null ? "" : compte.getMotDePasseHash();
        return org.springframework.security.core.userdetails.User.withUsername(email)
                .password(hash)
                .disabled(!actif)
                .authorities(List.of(new SimpleGrantedAuthority("COMPTE_" + compte.getType())))
                .build();
    }
}
