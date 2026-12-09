package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.security.JetonsRafraichissement;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * Désactivation du compte à la sortie d'un employé (lot 1 / 1g, F010, CDC §13.1 : « la sortie
 * validée par la RH désactive le compte le jour même »).
 *
 * <ul>
 *   <li>date de sortie aujourd'hui ou passée : compte désactivé tout de suite, sessions révoquées ;</li>
 *   <li>date future : désactivation <b>programmée</b> ({@code desactivationProgrammeeLe}),
 *       appliquée ce jour-là par {@link DesactivationsProgrammees} ; le compte est de toute façon
 *       refusé à partir de cette date ({@code ServiceDroits.estActif}).</li>
 * </ul>
 * Chaque cas va au journal des accès.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DesactivationCompteSortieConsommateur implements ConsommateurEvenement {

    private final CompteRepository compteRepository;
    private final JetonsRafraichissement jetons;
    private final JournalAcces journalAcces;
    private final ServiceDroits serviceDroits;
    private final Clock clock;

    @Override
    public String nom() {
        return "desactivation-compte-sortie";
    }

    @Override
    public Set<String> types() {
        return Set.of(TypesEvenement.EMPLOYE_SORTI);
    }

    @Override
    public void traiter(EvenementDomaine evenement) {
        Map<String, Object> payload = evenement.getPayload();
        String employeId = payload == null ? evenement.getAgregatId() : String.valueOf(payload.get("employeId"));
        Object brute = payload == null ? null : payload.get("dateSortie");
        LocalDate dateSortie = brute == null ? LocalDate.now(clock) : LocalDate.parse(brute.toString());
        for (Compte compte : compteRepository.findByEmployeId(employeId)) {
            if (!compte.isActif()) {
                continue;
            }
            if (!dateSortie.isAfter(LocalDate.now(clock))) {
                compte.setActif(false);
                compte.setMotifDesactivation("Sortie de l'employé le " + dateSortie);
                compte.setDesactivationProgrammeeLe(null);
                compteRepository.save(compte);
                jetons.revoquerCompte(compte.getId(), "sortie");
                journalAcces.changement(TypeEvenementAcces.DESACTIVATION_COMPTE, compte.getId(),
                        "sortie de l'employé le " + dateSortie, null);
            } else {
                compte.setDesactivationProgrammeeLe(dateSortie);
                compteRepository.save(compte);
                journalAcces.changement(TypeEvenementAcces.DESACTIVATION_PROGRAMMEE, compte.getId(),
                        "sortie de l'employé prévue le " + dateSortie, null);
            }
            serviceDroits.invalider(compte.email());
        }
    }
}
