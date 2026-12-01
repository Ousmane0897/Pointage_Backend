package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.Enum.rh.NiveauValidationConge;
import com.example.Pointage_Cleanic.entities.rh.DemandeConge;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Résolution des adresses à notifier pour le circuit de validation des congés,
 * partagée par l'e-mail et le WebSocket.
 *
 * <p>Les adresses sont normalisées en minuscules et dédoublonnées ; toute panne d'accès à
 * la base est capturée et loggée — une notification ne doit jamais faire échouer une
 * transition métier.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CongeDestinataireService {

    private final DossierEmployeRepository dossierEmployeRepository;
    private final ServiceDroits serviceDroits;

    /** Adresse du validateur de niveau 1 figé sur la demande. */
    public Optional<String> superieur(DemandeConge demande) {
        String id = demande.getSuperieurHierarchiqueId();
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try {
            return dossierEmployeRepository.findById(id)
                    .map(DossierEmploye::getEmail)
                    .filter(CongeDestinataireService::utilisable)
                    .map(CongeDestinataireService::normaliser);
        } catch (Exception e) {
            log.warn("Résolution du supérieur hiérarchique {} échouée : {}", id, e.getMessage());
            return Optional.empty();
        }
    }

    /** Adresse du demandeur (dossier employé). */
    public Optional<String> demandeur(DemandeConge demande) {
        if (demande.getEmployeId() == null) {
            return Optional.empty();
        }
        try {
            return dossierEmployeRepository.findById(demande.getEmployeId())
                    .map(DossierEmploye::getEmail)
                    .filter(CongeDestinataireService::utilisable)
                    .map(CongeDestinataireService::normaliser);
        } catch (Exception e) {
            log.warn("Résolution du demandeur {} échouée : {}", demande.getEmployeId(), e.getMessage());
            return Optional.empty();
        }
    }

    /** Validateurs RH (niveau 2) : comptes actifs avec VALIDATION sur {@code rh.conges}. */
    public Set<String> rh() {
        try {
            return serviceDroits.comptesActifs().stream()
                    .filter(d -> d.a(CongeIdentiteService.CLE_CONGES, NiveauDroit.VALIDATION))
                    .map(DroitsEffectifs::email)
                    .filter(CongeDestinataireService::utilisable)
                    .map(CongeDestinataireService::normaliser)
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        } catch (Exception e) {
            log.warn("Résolution des validateurs RH échouée : {}", e.getMessage());
            return Set.of();
        }
    }

    /** Direction Générale (niveau 3) : comptes actifs avec le droit sensible VALIDER_EN_DERNIER. */
    public Set<String> directionGenerale() {
        try {
            return serviceDroits.comptesActifs().stream()
                    .filter(d -> d.sensible(DroitSensible.VALIDER_EN_DERNIER))
                    .map(DroitsEffectifs::email)
                    .filter(CongeDestinataireService::utilisable)
                    .map(CongeDestinataireService::normaliser)
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        } catch (Exception e) {
            log.warn("Résolution de la Direction échouée : {}", e.getMessage());
            return Set.of();
        }
    }

    /**
     * Validateurs du niveau attendu par la demande — ceux qui doivent agir maintenant.
     * Pour le niveau 1, c'est le supérieur figé sur la demande, pas un rôle.
     */
    public Set<String> validateursDuNiveau(DemandeConge demande, NiveauValidationConge niveau) {
        if (niveau == null) {
            return Set.of();
        }
        return switch (niveau) {
            case SUPERIEUR -> superieur(demande).map(Set::of).orElseGet(Set::of);
            case RH -> rh();
            case DIRECTION_GENERALE -> directionGenerale();
        };
    }

    /** Fusionne plusieurs jeux d'adresses en conservant l'ordre et sans doublon. */
    @SafeVarargs
    public final Set<String> fusionner(Set<String>... jeux) {
        Set<String> resultat = new LinkedHashSet<>();
        for (Set<String> jeu : jeux) {
            if (jeu != null) {
                resultat.addAll(jeu);
            }
        }
        return resultat;
    }

    public Set<String> optionnel(Optional<String> email) {
        return email.map(Set::of).orElseGet(Set::of);
    }

    /** Validateurs déjà passés, pour les mettre en copie d'un refus. */
    public Set<String> validateursDejaPasses(DemandeConge demande) {
        Set<String> resultat = new LinkedHashSet<>();
        if (demande.getDecisionSuperieur() != null) {
            resultat.addAll(optionnel(superieur(demande)));
        }
        if (demande.getDecisionRh() != null) {
            resultat.addAll(rh());
        }
        if (demande.getDecisionDg() != null) {
            resultat.addAll(directionGenerale());
        }
        return resultat;
    }

    public List<String> enListe(Set<String> emails) {
        return List.copyOf(emails);
    }

    private static boolean utilisable(String email) {
        return email != null && !email.isBlank();
    }

    private static String normaliser(String email) {
        return email.trim().toLowerCase();
    }
}
