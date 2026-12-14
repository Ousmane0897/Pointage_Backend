package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementCompteRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementCompteDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.GardeFouComptesException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Écran de rapprochement des comptes sans fiche du Personnel (lot 1 / 1d, repris de 1g) : cas
 * ouverts par la migration 0034 (nature {@code COMPTE} de {@code rapprochements}).
 *
 * <p>Décision ({@link DecisionRapprochementCompteRequest}) dans une transaction
 * ({@link ExecuteurTransactionnel}), tracée au journal d'audit et au journal des accès :
 * <ul>
 *   <li>{@code LIER} : la fiche existe (404) et n'a pas déjà de compte (409 {@code COMPTE_EXISTANT}) ;
 *       prénom, nom et poste relus dans la fiche ;</li>
 *   <li>{@code EXTERNE} : date de fin obligatoire, non passée (400) ;</li>
 *   <li>{@code TECHNIQUE} : compte sans personne derrière (1m pour son usage) ;</li>
 *   <li>garde-fous de 1g : pas sur son propre compte (403 {@code AUTO_MODIFICATION}) ; toute
 *       décision sur un compte qui porte le profil DIRECTION ou ADMIN, quelle que soit l'action, est
 *       réservée à un compte DIRECTION (403 {@code RESERVE_DIRECTION}, consigne du 10/12) ; changer
 *       le type d'un compte qui porte un droit sensible aussi ; cas déjà tranché ou modifié
 *       entre-temps → 409.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class RapprochementComptesService {

    private static final String OBJET = "Compte";
    static final String COMPTES = "comptes";

    private final MongoTemplate mongoTemplate;
    private final CompteRepository compteRepository;
    private final ProfilRepository profilRepository;
    private final DossierEmployeRepository dossierEmployeRepository;
    private final ServiceDroits serviceDroits;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAudit journalAudit;
    private final JournalAcces journalAcces;
    private final ExecuteurTransactionnel executeur;
    private final Clock clock;
    private final IdentiteComptes identiteComptes;

    /** Cas de rapprochement des comptes ; {@code statut} absent = à traiter. */
    public List<RapprochementCompteDto> lister(StatutRapprochement statut) {
        Query q = new Query(Criteria.where("nature").is(NatureRapprochement.COMPTE)
                .and("statut").is(statut == null ? StatutRapprochement.A_TRAITER : statut))
                .with(Sort.by("creeLe", "id"));
        List<Rapprochement> cas = mongoTemplate.find(q, Rapprochement.class);
        Set<String> fichesLiees = new HashSet<>();
        mongoTemplate.find(new Query(Criteria.where("employeId").ne(null)), Compte.class)
                .forEach(c -> fichesLiees.add(c.getEmployeId()));
        return cas.stream().map(r -> versDto(r, fichesLiees)).toList();
    }

    public RapprochementCompteDto lire(String id) {
        Rapprochement r = charger(id);
        Set<String> fichesLiees = new HashSet<>();
        mongoTemplate.find(new Query(Criteria.where("employeId").ne(null)), Compte.class)
                .forEach(c -> fichesLiees.add(c.getEmployeId()));
        return versDto(r, fichesLiees);
    }

    public RapprochementCompteDto decider(String id, DecisionRapprochementCompteRequest d) {
        Compte decide = executeur.executer(() -> {
            DroitsEffectifs auteur = serviceDroits.pourEmail(currentUserProvider.currentEmail())
                    .filter(DroitsEffectifs::actif).orElseThrow(() -> new AccessDeniedException("Compte inactif"));
            Rapprochement cas = charger(id);
            if (d.version() != null && !d.version().equals(cas.getVersion())) {
                throw new OptimisticLockingFailureException("Le cas a été modifié entre-temps : rechargez-le.");
            }
            if (cas.getStatut() == StatutRapprochement.TRAITE) {
                throw dejaTranche();
            }
            Compte compte = compteRepository.findById(cas.getObjetId())
                    .orElseThrow(() -> new ResourceNotFoundException("Compte introuvable : " + cas.getObjetId()));
            if (!compte.isARelier()) {
                throw dejaTranche();
            }
            if (Objects.equals(auteur.compteId(), compte.getId())) {
                throw GardeFouComptesException.autoModification();
            }
            controlerCompteDirectionOuAdmin(auteur, compte);
            Compte avant = compte.toBuilder().build();
            String motif = d.motif().trim();
            switch (d.action()) {
                case LIER -> {
                    if (d.employeId() == null || d.employeId().isBlank()) {
                        throw new IllegalArgumentException("Choisissez la fiche du Personnel à rattacher (employeId).");
                    }
                    DossierEmploye fiche = dossierEmployeRepository.findById(d.employeId())
                            .orElseThrow(() -> new ResourceNotFoundException("Fiche du Personnel introuvable : " + d.employeId()));
                    if (!compteRepository.findByEmployeId(fiche.getId()).isEmpty()) {
                        throw GardeFouComptesException.compteExistant("Cette fiche du Personnel a déjà un compte.");
                    }
                    compte.setEmployeId(fiche.getId());
                    // 1d-2 : l'identité vient désormais de la fiche (IdentiteComptes) ; les copies sont effacées.
                    compte.setPrenom(null);
                    compte.setNom(null);
                    compte.setPoste(null);
                }
                case EXTERNE -> {
                    if (d.dateExpiration() == null) {
                        throw new IllegalArgumentException("Un accès externe a une date de fin (dateExpiration obligatoire).");
                    }
                    if (d.dateExpiration().isBefore(LocalDate.now(clock))) {
                        throw new IllegalArgumentException("La date de fin d'un accès externe ne peut pas être passée.");
                    }
                    controlerChangementDeType(auteur, compte);
                    compte.setType(TypeCompte.EXTERNE);
                    compte.setDateExpiration(d.dateExpiration());
                }
                case TECHNIQUE -> {
                    controlerChangementDeType(auteur, compte);
                    compte.setType(TypeCompte.TECHNIQUE);
                }
            }
            compte.setARelier(false);
            Compte enregistre = compteRepository.save(compte);

            cas.setStatut(StatutRapprochement.TRAITE);
            cas.setMajLe(clock.instant());
            cas.setDecision(Rapprochement.Decision.builder()
                    .action(d.action().name())
                    .cibleId(d.action() == DecisionRapprochementCompteRequest.Action.LIER ? d.employeId() : null)
                    .motif(motif)
                    .auteurCompteId(auteur.compteId())
                    .auteurNom(currentUserProvider.currentUserNom())
                    .le(clock.instant())
                    .build());
            mongoTemplate.save(cas);

            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, compte.getId(), null, avant, enregistre, motif);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("action", d.action().name());
            if (enregistre.getEmployeId() != null) {
                details.put("employeId", enregistre.getEmployeId());
            }
            journalAcces.changement(TypeEvenementAcces.RAPPROCHEMENT_COMPTE, compte.getId(), motif, details);
            return enregistre;
        });
        serviceDroits.invalider(decide.email());
        return lire(id);
    }

    /** Compte porteur du profil DIRECTION ou ADMIN : toute décision est réservée à DIRECTION. */
    private void controlerCompteDirectionOuAdmin(DroitsEffectifs auteur, Compte compte) {
        if (auteur.aLeProfil(Profil.DIRECTION) || compte.getProfilIds() == null || compte.getProfilIds().isEmpty()) {
            return;
        }
        boolean directionOuAdmin = profilRepository.findAllById(compte.getProfilIds()).stream()
                .anyMatch(p -> Profil.DIRECTION.equals(p.getCode()) || Profil.ADMIN.equals(p.getCode()));
        if (directionOuAdmin) {
            throw GardeFouComptesException.reserveDirection();
        }
    }

    /** Changer le type d'un compte porteur d'un profil réservé (DIRECTION, ADMIN, sensible) : DIRECTION seule. */
    private void controlerChangementDeType(DroitsEffectifs auteur, Compte compte) {
        if (auteur.aLeProfil(Profil.DIRECTION) || compte.getProfilIds() == null) {
            return;
        }
        boolean reserve = profilRepository.findAllById(compte.getProfilIds()).stream()
                .anyMatch(GestionComptesService::reserve);
        if (reserve) {
            throw GardeFouComptesException.reserveDirection();
        }
    }

    private static GardeFouComptesException dejaTranche() {
        return new GardeFouComptesException(HttpStatus.CONFLICT, "DEJA_TRANCHE",
                "Ce cas a déjà été tranché : rechargez la liste.");
    }

    private Rapprochement charger(String id) {
        Rapprochement r = mongoTemplate.findById(id, Rapprochement.class);
        if (r == null || r.getNature() != NatureRapprochement.COMPTE) {
            throw new ResourceNotFoundException("Cas de rapprochement introuvable : " + id);
        }
        return r;
    }

    private RapprochementCompteDto versDto(Rapprochement r, Set<String> fichesLiees) {
        Compte c = mongoTemplate.findById(r.getObjetId(), Compte.class);
        List<RapprochementCompteDto.FicheCandidate> candidats = r.getCandidatsIds() == null ? List.of()
                : dossierEmployeRepository.findAllById(r.getCandidatsIds()).stream()
                .map(f -> new RapprochementCompteDto.FicheCandidate(f.getId(), f.getMatricule(), f.getNom(),
                        f.getPrenom(), f.getPoste(), fichesLiees.contains(f.getId())))
                .toList();
        Rapprochement.Decision dec = r.getDecision();
        IdentiteComptes.Identite identite = c == null ? null : identiteComptes.de(c);
        return new RapprochementCompteDto(r.getId(), r.getObjetId(),
                c == null ? null : c.email(), identite == null ? null : identite.prenom(),
                identite == null ? null : identite.nom(),
                c != null && c.isActif(), r.getMotif(), candidats, r.getStatut(),
                dec == null ? null : new RapprochementCompteDto.DecisionCompte(dec.getAction(), dec.getCibleId(),
                        dec.getMotif(), dec.getAuteurNom(), dec.getLe()),
                r.getCreeLe(), r.getVersion());
    }
}
