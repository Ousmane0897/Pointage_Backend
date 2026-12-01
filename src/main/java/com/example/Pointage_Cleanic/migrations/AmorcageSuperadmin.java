package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.security.SecretsRequisVerificateur;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Amorçage du <b>premier compte Direction</b> (lot 1 / 1g ; ex-super-administrateur, ex-
 * {@code DataLoader.seedSuperadmin}).
 *
 * <p>Volontairement hors Mongock (écart documenté avec D2 en 1a) : il dépend de variables
 * d'environnement. Il ne fait rien si un compte DIRECTION actif existe (cas normal après la
 * migration 0025, où le compte de la Directrice reçoit DIRECTION + ADMIN). Sinon :
 * <ul>
 *   <li>adresse {@code SUPERADMIN_EMAIL}, mot de passe initial {@code SUPERADMIN_INITIAL_PASSWORD},
 *       jamais de valeur par défaut, contrôlés par {@link SecretsRequisVerificateur#verifierAmorcage}
 *       (en prod, une variable absente refuse le démarrage ; ailleurs, l'amorçage est sauté) ;</li>
 *   <li>compte INTERNE avec les profils DIRECTION + ADMIN, changement de mot de passe exigé à la
 *       première connexion, à relier à sa fiche du Personnel (1d).</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AmorcageSuperadmin implements CommandLineRunner {

    private final CompteRepository compteRepository;
    private final ProfilRepository profilRepository;
    private final ServiceDroits serviceDroits;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;
    private final Clock clock;

    @Override
    public void run(String... args) {
        seedSuperadmin();
    }

    void seedSuperadmin() {
        Profil direction = profilRepository.findByCode(Profil.DIRECTION).orElse(null);
        Profil admin = profilRepository.findByCode(Profil.ADMIN).orElse(null);
        if (direction == null || admin == null) {
            log.warn("Amorçage du compte Direction sauté : profils DIRECTION / ADMIN absents (ChangeUnit 0024).");
            return;
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        boolean directionActive = compteRepository.findByProfilIdsContainingAndActifTrue(direction.getId()).stream()
                .anyMatch(c -> ServiceDroits.estActif(c, aujourdhui));
        if (directionActive) {
            return;
        }
        List<String> manquants = SecretsRequisVerificateur.verifierAmorcage(environment);
        if (!manquants.isEmpty()) {
            log.warn("Aucun compte Direction actif, amorçage sauté : variable(s) {} non définie(s).", manquants);
            return;
        }
        String email = Compte.normaliserEmail(environment.getProperty("SUPERADMIN_EMAIL"));
        if (compteRepository.findByIdentifiantsEmail(email).isPresent()) {
            log.warn("Aucun compte Direction actif, mais le compte {} existe déjà : rien n'est créé.", "SUPERADMIN_EMAIL");
            return;
        }
        Compte compte = Compte.builder()
                .type(TypeCompte.INTERNE)
                .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, null))
                .motDePasseHash(passwordEncoder.encode(environment.getProperty("SUPERADMIN_INITIAL_PASSWORD")))
                .profilIds(new ArrayList<>(List.of(direction.getId(), admin.getId())))
                .perimetre(new Compte.Perimetre())
                .doubleAuthentification(true)
                .actif(true)
                .mustChangePassword(true)
                .aRelier(true)
                .creeLe(clock.instant())
                .build();
        compteRepository.save(compte);
        serviceDroits.invalider(email);
        log.info("Compte Direction initial créé (DIRECTION + ADMIN, changement de mot de passe exigé).");
    }
}
