package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.CatalogueDroitsDto;
import com.example.Pointage_Cleanic.Dto.comptes.ProfilDto;
import com.example.Pointage_Cleanic.Dto.comptes.ProfilRequest;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.exception.GardeFouComptesException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Gestion des profils (lot 1 / 1g, D9, CDC §13.1 « Profils et droits ») : un niveau par
 * sous-rubrique du catalogue, des droits sensibles cochés un par un, la double authentification.
 *
 * <ul>
 *   <li>un profil TECHNIQUE (ADMIN) n'a de droits que sur {@code parametres.*} et aucun droit
 *       sensible (400 sinon) ;</li>
 *   <li>garde-fous : modifier un profil que l'on porte modifie ses propres droits (403
 *       {@code AUTO_MODIFICATION}) ; modifier DIRECTION, ADMIN ou un profil porteur d'un droit
 *       sensible, ou cocher un droit sensible, est réservé à un compte DIRECTION (403
 *       {@code RESERVE_DIRECTION}) ; désactiver DIRECTION est refusé (409 {@code DERNIERE_DIRECTION}) ;</li>
 *   <li>pas de suppression : un profil se désactive ; chaque changement est journalisé.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class GestionProfilsService {

    private static final String OBJET = "Profil";

    private final ProfilRepository profilRepository;
    private final CompteRepository compteRepository;
    private final CatalogueDroits catalogue;
    private final ServiceDroits serviceDroits;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAcces journalAcces;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;
    private final Clock clock;

    public List<ProfilDto> lister() {
        LocalDate aujourdhui = LocalDate.now(clock);
        return profilRepository.findAll().stream()
                .sorted(Comparator.comparing(Profil::getCode))
                .map(p -> versDto(p, compteRepository.findByProfilIdsContainingAndActifTrue(p.getId()).stream()
                        .filter(c -> ServiceDroits.estActif(c, aujourdhui)).count()))
                .toList();
    }

    public ProfilDto lire(String id) {
        Profil p = charger(id);
        return versDto(p, compteRepository.findByProfilIdsContainingAndActifTrue(id).size());
    }

    public CatalogueDroitsDto catalogue() {
        return new CatalogueDroitsDto(
                catalogue.rubriques().stream()
                        .map(r -> new CatalogueDroitsDto.RubriqueDto(r.code(), r.libelle(), r.sousRubriques().stream()
                                .filter(s -> !s.calculee())
                                .map(s -> new CatalogueDroitsDto.SousRubriqueDto(s.cle(), s.libelle(), s.groupe(), s.lecturePure()))
                                .toList()))
                        .toList(),
                Arrays.stream(DroitSensible.values()).filter(DroitSensible::cochable)
                        .map(d -> new CatalogueDroitsDto.SensibleDto(d.name(), d.libelle())).toList());
    }

    public ProfilDto creer(ProfilRequest r) {
        Profil cree = executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            String code = r.code() == null ? null : r.code().trim().toUpperCase(Locale.ROOT).replace(' ', '_');
            if (code == null || code.isBlank()) {
                throw new IllegalArgumentException("Le code du profil est obligatoire.");
            }
            if (profilRepository.findByCode(code).isPresent()) {
                throw GardeFouComptesException.compteExistant("Un profil existe déjà avec ce code : " + code);
            }
            Profil p = Profil.builder()
                    .code(code)
                    .libelle(r.libelle().trim())
                    .description(r.description())
                    .nature(r.nature() == null ? NatureProfil.METIER : r.nature())
                    .droits(Profil.versListe(droitsValides(r.droits(), r.nature())))
                    .droitsSensibles(sensiblesValides(r.droitsSensibles(), r.nature()))
                    .doubleAuthentification(r.doubleAuthentification())
                    .actif(true)
                    .origine(Profil.ORIGINE_SAISIE)
                    .creeLe(clock.instant())
                    .modifieLe(clock.instant())
                    .build();
            if (!p.getDroitsSensibles().isEmpty() && !auteur.aLeProfil(Profil.DIRECTION)) {
                throw GardeFouComptesException.reserveDirection();
            }
            Profil enregistre = profilRepository.save(p);
            journalAudit.enregistrer(ActionAudit.CREATION, OBJET, enregistre.getId(), enregistre.getCode(), null, enregistre, null);
            journalAcces.changement(TypeEvenementAcces.CREATION_PROFIL, null, null,
                    Map.of("profil", enregistre.getCode()));
            return enregistre;
        });
        serviceDroits.invaliderTout();
        return lire(cree.getId());
    }

    public ProfilDto modifier(String id, ProfilRequest r) {
        executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            Profil p = charger(id);
            if (r.version() != null && !r.version().equals(p.getVersion())) {
                throw new OptimisticLockingFailureException("Le profil a été modifié entre-temps : rechargez-le.");
            }
            interdireSonPropreProfil(auteur, p);
            Set<DroitSensible> sensibles = sensiblesValides(r.droitsSensibles(), p.getNature());
            boolean touchePrivilege = GestionComptesService.reserve(p) || !sensibles.isEmpty();
            if (touchePrivilege && !auteur.aLeProfil(Profil.DIRECTION)) {
                throw GardeFouComptesException.reserveDirection();
            }
            Set<DroitSensible> sensiblesAvant = EnumSet.noneOf(DroitSensible.class);
            if (p.getDroitsSensibles() != null) {
                sensiblesAvant.addAll(p.getDroitsSensibles());
            }
            Profil avant = p.toBuilder().droits(new java.util.ArrayList<>(p.getDroits()))
                    .droitsSensibles(sensiblesAvant).build();
            p.setLibelle(r.libelle().trim());
            p.setDescription(r.description());
            p.setDroits(Profil.versListe(droitsValides(r.droits(), p.getNature())));
            p.setDroitsSensibles(sensibles);
            p.setDoubleAuthentification(r.doubleAuthentification());
            p.setModifieLe(clock.instant());
            Profil enregistre = profilRepository.save(p);
            recalculerDoubleAuthentification(enregistre.getId());
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, enregistre.getCode(), avant, enregistre, null);
            journalAcces.changement(TypeEvenementAcces.MODIFICATION_PROFIL, null, null,
                    Map.of("profil", enregistre.getCode()));
            return enregistre;
        });
        serviceDroits.invaliderTout();
        return lire(id);
    }

    public ProfilDto changerEtat(String id, boolean actif) {
        executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            Profil p = charger(id);
            if (p.isActif() == actif) {
                return p;
            }
            interdireSonPropreProfil(auteur, p);
            if (!actif && Profil.DIRECTION.equals(p.getCode())) {
                throw GardeFouComptesException.derniereDirection();
            }
            if (GestionComptesService.reserve(p) && !auteur.aLeProfil(Profil.DIRECTION)) {
                throw GardeFouComptesException.reserveDirection();
            }
            Profil avant = p.toBuilder().build();
            p.setActif(actif);
            p.setModifieLe(clock.instant());
            Profil enregistre = profilRepository.save(p);
            recalculerDoubleAuthentification(enregistre.getId());
            journalAudit.enregistrer(actif ? ActionAudit.MODIFICATION : ActionAudit.DESACTIVATION, OBJET, id,
                    enregistre.getCode(), avant, enregistre, null);
            journalAcces.changement(TypeEvenementAcces.MODIFICATION_PROFIL, null, actif ? "réactivation" : "désactivation",
                    Map.of("profil", enregistre.getCode()));
            return enregistre;
        });
        serviceDroits.invaliderTout();
        return lire(id);
    }

    /**
     * 1k : la case « double authentification » d'un profil, ou son état, a pu changer. Le drapeau
     * {@code Compte.doubleAuthentification} des comptes qui le portent est recalculé depuis leurs
     * profils actifs, dans la même transaction (la connexion, elle, relit toujours les profils).
     */
    private void recalculerDoubleAuthentification(String profilId) {
        for (com.example.Pointage_Cleanic.entities.comptes.Compte c : compteRepository.findByProfilIdsContaining(profilId)) {
            boolean exigee = profilRepository.findAllById(c.getProfilIds()).stream()
                    .anyMatch(p -> p.isActif() && p.isDoubleAuthentification());
            if (c.isDoubleAuthentification() != exigee) {
                c.setDoubleAuthentification(exigee);
                compteRepository.save(c);
            }
        }
    }

    // ─── Contrôles ──────────────────────────────────────────────────────────────────────────

    private DroitsEffectifs auteur() {
        return serviceDroits.pourEmail(currentUserProvider.currentEmail()).filter(DroitsEffectifs::actif)
                .orElseThrow(() -> new AccessDeniedException("Compte inactif"));
    }

    private void interdireSonPropreProfil(DroitsEffectifs auteur, Profil p) {
        Compte moi = compteRepository.findById(auteur.compteId()).orElse(null);
        if (moi != null && moi.getProfilIds() != null && moi.getProfilIds().contains(p.getId())) {
            throw GardeFouComptesException.autoModification();
        }
    }

    private Map<String, NiveauDroit> droitsValides(Map<String, NiveauDroit> droits, NatureProfil nature) {
        Map<String, NiveauDroit> m = new LinkedHashMap<>();
        if (droits == null) {
            return m;
        }
        droits.forEach((cle, niveau) -> {
            CatalogueDroits.SousRubrique s = catalogue.sousRubrique(cle)
                    .orElseThrow(() -> new IllegalArgumentException("Sous-rubrique inconnue : " + cle));
            if (s.calculee()) {
                throw new IllegalArgumentException("Sous-rubrique calculée, non réglable : " + cle);
            }
            if (nature == NatureProfil.TECHNIQUE && niveau != NiveauDroit.AUCUN && !cle.startsWith("parametres.")) {
                throw new IllegalArgumentException("Un profil technique n'a aucun droit métier : " + cle);
            }
            if (niveau != null && niveau != NiveauDroit.AUCUN) {
                m.put(cle, niveau);
            }
        });
        return m;
    }

    private static Set<DroitSensible> sensiblesValides(Set<DroitSensible> sensibles, NatureProfil nature) {
        if (sensibles == null || sensibles.isEmpty()) {
            return EnumSet.noneOf(DroitSensible.class);
        }
        if (sensibles.stream().anyMatch(d -> !d.cochable())) {
            throw new IllegalArgumentException("Les données de santé et les coordonnées suivent une règle fixe : non cochables.");
        }
        if (nature == NatureProfil.TECHNIQUE) {
            throw new IllegalArgumentException("Un profil technique n'a aucun droit sensible.");
        }
        return EnumSet.copyOf(sensibles);
    }

    private Profil charger(String id) {
        return profilRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Profil introuvable : " + id));
    }

    private static ProfilDto versDto(Profil p, long nombreComptes) {
        return new ProfilDto(p.getId(), p.getCode(), p.getLibelle(), p.getDescription(), p.getNature(),
                p.droitsParCle(), p.getDroitsSensibles() == null ? Set.of() : p.getDroitsSensibles(),
                p.isDoubleAuthentification(), p.isActif(), p.getOrigine(), nombreComptes, p.getVersion());
    }
}
