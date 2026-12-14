package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.MoiDroitsDto;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Securite;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Droits du compte connecté pour le front (lot 1 / 1g, D9).
 *
 * <p>Deux sous-rubriques des congés sont <b>calculées</b>, jamais en base (reprise de
 * {@code CongeModuleEnricher}, supprimé avec le claim {@code modules}) :
 * <ul>
 *   <li>{@code rh.congesMesDemandes} : tout compte rattaché à une fiche du Personnel ;</li>
 *   <li>{@code rh.congesValidation} : qui encadre au moins un employé (validateur de niveau 1).</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MoiService {

    private final Droits droits;
    private final CurrentUserProvider currentUserProvider;
    private final DossierEmployeRepository dossierEmployeRepository;
    private final ParametreService parametres;
    private final Clock clock;
    private final IdentiteComptes identiteComptes;

    public MoiDroitsDto droits() {
        DroitsEffectifs d = droits.effectifs().filter(DroitsEffectifs::actif)
                .orElseThrow(() -> new AccessDeniedException("Compte inactif"));
        Compte compte = currentUserProvider.compteCourant().orElseThrow(() -> new AccessDeniedException("Compte inconnu"));

        Map<String, NiveauDroit> niveaux = new LinkedHashMap<>(d.niveaux());
        ajouterDroitsCalcules(compte, niveaux);

        LocalDate aujourdhui = LocalDate.now(clock);
        IdentiteComptes.Identite identite = identiteComptes.de(compte);
        return new MoiDroitsDto(
                new MoiDroitsDto.CompteMoi(compte.getId(), compte.email(), identite.prenom(), identite.nom(),
                        identite.nomComplet(), compte.getType(), compte.getEmployeId(), d.profils(),
                        compte.isMustChangePassword()),
                niveaux,
                d.sensibles(),
                d.siteIds(),
                parametres.entierA(Securite.INACTIVITE_MINUTES, aujourdhui),
                parametres.entierA(Securite.DUREE_ACCES_MINUTES, aujourdhui));
    }

    private void ajouterDroitsCalcules(Compte compte, Map<String, NiveauDroit> niveaux) {
        try {
            String employeId = compte.getEmployeId();
            if (employeId == null && compte.email() != null) {
                List<DossierEmploye> dossiers = dossierEmployeRepository.findByEmailIgnoreCase(compte.email());
                employeId = dossiers.isEmpty() ? null : dossiers.get(0).getId();
            }
            if (employeId == null) {
                return;
            }
            niveaux.merge("rh.congesMesDemandes", NiveauDroit.SAISIE, NiveauDroit::max);
            if (dossierEmployeRepository.existsBySuperieurHierarchiqueId(employeId)) {
                niveaux.merge("rh.congesValidation", NiveauDroit.VALIDATION, NiveauDroit::max);
            }
        } catch (RuntimeException e) {
            // Un incident sur l'organigramme ne doit pas empêcher la lecture des droits.
            log.warn("Droits calculés des congés indisponibles : {}", e.getClass().getSimpleName());
        }
    }
}
