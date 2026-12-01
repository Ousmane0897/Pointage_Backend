package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.security.JetonsRafraichissement;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Applique les désactivations programmées (sortie d'un employé à une date future, lot 1 / 1g) :
 * chaque jour à 00 h 05 (heure de Dakar), et au besoin à la demande ({@link #appliquer()}). Le
 * compte est déjà refusé à partir de la date ({@code ServiceDroits.estActif}) : ce passage rend
 * l'état lisible dans l'écran des comptes et révoque les sessions.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DesactivationsProgrammees {

    private final CompteRepository compteRepository;
    private final JetonsRafraichissement jetons;
    private final JournalAcces journalAcces;
    private final ServiceDroits serviceDroits;
    private final ExecuteurTransactionnel executeur;
    private final Clock clock;

    @Scheduled(cron = "0 5 0 * * *", zone = "Africa/Dakar")
    public void planifie() {
        appliquer();
    }

    public int appliquer() {
        LocalDate aujourdhui = LocalDate.now(clock);
        int n = 0;
        for (Compte c : compteRepository.findByActifTrueAndDesactivationProgrammeeLeLessThanEqual(aujourdhui)) {
            executeur.executer(() -> {
                c.setActif(false);
                c.setMotifDesactivation("Sortie de l'employé le " + c.getDesactivationProgrammeeLe());
                compteRepository.save(c);
                jetons.revoquerCompte(c.getId(), "sortie");
                journalAcces.changement(TypeEvenementAcces.DESACTIVATION_COMPTE, c.getId(),
                        "sortie de l'employé le " + c.getDesactivationProgrammeeLe(), null);
            });
            serviceDroits.invalider(c.email());
            n++;
        }
        if (n > 0) {
            log.info("Désactivations programmées appliquées : {}", n);
        }
        return n;
    }
}
