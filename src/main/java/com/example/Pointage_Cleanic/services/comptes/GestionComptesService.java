package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.CompteDto;
import com.example.Pointage_Cleanic.Dto.comptes.CreationCompteRequest;
import com.example.Pointage_Cleanic.Dto.comptes.ModificationCompteRequest;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.GardeFouComptesException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.repositories.comptes.TentativeConnexionRepository;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import com.example.Pointage_Cleanic.security.JetonsRafraichissement;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Gestion des comptes (lot 1 / 1g, D9, CDC §13.1 « Utilisateurs »), écrans Paramètres et accès.
 *
 * <ul>
 *   <li>un compte INTERNE part d'une fiche du Personnel (identité lue, jamais ressaisie) ; un compte
 *       EXTERNE a une date de fin ;</li>
 *   <li>garde-fous (testés) : un compte ne modifie jamais ses propres profils, droits ou périmètre
 *       (403 {@code AUTO_MODIFICATION}) ; seul un compte DIRECTION attribue ou retire DIRECTION,
 *       ADMIN ou un profil qui porte un droit sensible (403 {@code RESERVE_DIRECTION}) ; il reste
 *       toujours au moins un compte DIRECTION actif (409 {@code DERNIERE_DIRECTION}) ;</li>
 *   <li>chaque changement va au journal des accès et au journal d'audit, dans la transaction ;
 *       une désactivation révoque les sessions du compte.</li>
 * </ul>
 * Pas de suppression : un compte se désactive (règle 5 du CDC).
 */
@Service
@RequiredArgsConstructor
public class GestionComptesService {

    private static final String OBJET = "Compte";

    private final CompteRepository compteRepository;
    private final ProfilRepository profilRepository;
    private final TentativeConnexionRepository tentativeRepository;
    private final DossierEmployeRepository dossierEmployeRepository;
    private final SiteClientRepository siteClientRepository;
    private final ServiceDroits serviceDroits;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAcces journalAcces;
    private final JournalAudit journalAudit;
    private final JetonsRafraichissement jetons;
    private final ExecuteurTransactionnel executeur;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final IdentiteComptes identiteComptes;

    // ─── Lecture ────────────────────────────────────────────────────────────────────────────

    public List<CompteDto> lister() {
        Map<String, Profil> profils = profilsParId();
        List<Compte> comptes = compteRepository.findAll();
        // 1d-2 : noms des comptes reliés lus dans les fiches, en une seule requête pour toute la liste.
        Map<String, DossierEmploye> fiches = identiteComptes.fiches(comptes);
        return comptes.stream()
                .map(c -> versDto(c, profils, fiches))
                .sorted(Comparator.comparing((CompteDto d) -> nomTri(d)))
                .toList();
    }

    public CompteDto lire(String id) {
        Compte c = charger(id);
        return versDto(c, profilsParId(), identiteComptes.fiches(List.of(c)));
    }

    private static String nomTri(CompteDto d) {
        String complet = ((d.prenom() == null ? "" : d.prenom().trim()) + " " + (d.nom() == null ? "" : d.nom().trim())).trim();
        return (complet.isBlank() ? (d.email() == null ? "" : d.email()) : complet).toLowerCase(java.util.Locale.ROOT);
    }

    // ─── Écriture ───────────────────────────────────────────────────────────────────────────

    public CompteDto creer(CreationCompteRequest r) {
        Compte cree = executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            List<Profil> profils = profilsActifs(r.profilIds());
            controlerAttributionReservee(auteur, List.of(), profils);
            List<String> sites = sitesValides(r.siteIds());

            Compte.CompteBuilder b = Compte.builder()
                    .type(r.type())
                    .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                    .profilIds(new ArrayList<>(profils.stream().map(Profil::getId).toList()))
                    .perimetre(new Compte.Perimetre(new ArrayList<>(sites), new ArrayList<>()))
                    .doubleAuthentification(profils.stream().anyMatch(Profil::isDoubleAuthentification))
                    .actif(true)
                    .mustChangePassword(true)
                    .motDePasseHash(passwordEncoder.encode(r.motDePasseInitial()))
                    .creeLe(clock.instant())
                    .creeParId(auteur.compteId());
            String email;
            switch (r.type()) {
                case INTERNE -> {
                    if (r.employeId() == null || r.employeId().isBlank()) {
                        throw new IllegalArgumentException("Un compte interne part d'une fiche du Personnel : employeId obligatoire.");
                    }
                    DossierEmploye d = dossierEmployeRepository.findById(r.employeId())
                            .orElseThrow(() -> new ResourceNotFoundException("Fiche du Personnel introuvable : " + r.employeId()));
                    if (!compteRepository.findByEmployeId(d.getId()).isEmpty()) {
                        throw GardeFouComptesException.compteExistant("Cette fiche du Personnel a déjà un compte.");
                    }
                    email = Compte.normaliserEmail(d.getEmail() != null && !d.getEmail().isBlank() ? d.getEmail() : r.email());
                    // 1d-2 : l'identité reste dans la fiche, jamais recopiée sur le compte (IdentiteComptes).
                    b.employeId(d.getId());
                }
                case EXTERNE -> {
                    if (r.dateExpiration() == null) {
                        throw new IllegalArgumentException("Un accès externe a une date de fin (dateExpiration obligatoire).");
                    }
                    if (r.dateExpiration().isBefore(LocalDate.now(clock))) {
                        throw new IllegalArgumentException("La date de fin d'un accès externe ne peut pas être passée.");
                    }
                    if (r.nom() == null || r.nom().isBlank()) {
                        throw new IllegalArgumentException("Le nom est obligatoire pour un accès externe.");
                    }
                    email = Compte.normaliserEmail(r.email());
                    b.prenom(r.prenom()).nom(r.nom()).dateExpiration(r.dateExpiration());
                }
                default -> throw new IllegalArgumentException(
                        "Type de compte non créable ici : " + r.type() + " (les comptes agents viennent en 1m).");
            }
            if (email == null || email.isBlank() || !email.contains("@")) {
                throw new IllegalArgumentException("Adresse e-mail obligatoire (absente de la fiche du Personnel).");
            }
            if (compteRepository.findByIdentifiantsEmail(email).isPresent()) {
                throw GardeFouComptesException.compteExistant("Un compte existe déjà avec cette adresse.");
            }
            Compte compte = compteRepository.save(b.identifiants(new Compte.Identifiants(email, null)).build());
            journalAudit.enregistrer(ActionAudit.CREATION, OBJET, compte.getId(), null, null, compte, null);
            journalAcces.changement(TypeEvenementAcces.CREATION_COMPTE, compte.getId(), null,
                    details("profils", codes(profils), "type", r.type().name()));
            return compte;
        });
        serviceDroits.invalider(cree.email());
        return lire(cree.getId());
    }

    public CompteDto modifier(String id, ModificationCompteRequest r) {
        Compte modifie = executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            Compte compte = charger(id);
            verifierVersion(compte, r.version());
            interdireAutoModification(auteur, compte);
            Compte avant = copie(compte);

            if (r.profilIds() != null) {
                List<Profil> anciens = profilsDe(compte.getProfilIds());
                List<Profil> nouveaux = profilsActifs(r.profilIds());
                controlerDirectionRestante(compte, nouveaux.stream().anyMatch(p -> Profil.DIRECTION.equals(p.getCode())));
                controlerAttributionReservee(auteur, anciens, nouveaux);
                compte.setProfilIds(new ArrayList<>(nouveaux.stream().map(Profil::getId).toList()));
                compte.setDoubleAuthentification(nouveaux.stream().anyMatch(Profil::isDoubleAuthentification));
            }
            if (r.siteIds() != null) {
                compte.getPerimetre().setSiteIds(new ArrayList<>(sitesValides(r.siteIds())));
            }
            if (r.dateExpiration() != null) {
                if (compte.getType() != TypeCompte.EXTERNE) {
                    throw new IllegalArgumentException("Seul un accès externe a une date de fin.");
                }
                compte.setDateExpiration(r.dateExpiration());
            }
            Compte enregistre = compteRepository.save(compte);
            verifierDirectionRestante();
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, null, avant, enregistre, null);
            journalAcces.changement(TypeEvenementAcces.MODIFICATION_DROITS, id, null,
                    details("profils", codes(profilsDe(enregistre.getProfilIds())),
                            "sites", enregistre.getPerimetre().getSiteIds()));
            return enregistre;
        });
        serviceDroits.invalider(modifie.email());
        return lire(id);
    }

    public CompteDto desactiver(String id, String motif) {
        Compte desactive = executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            Compte compte = charger(id);
            interdireAutoModification(auteur, compte);
            if (!compte.isActif()) {
                return compte;
            }
            controlerDirectionRestante(compte, false);
            controlerAttributionReservee(auteur, profilsDe(compte.getProfilIds()), List.of());
            Compte avant = copie(compte);
            compte.setActif(false);
            compte.setMotifDesactivation(motif);
            Compte enregistre = compteRepository.save(compte);
            verifierDirectionRestante();
            jetons.revoquerCompte(id, "désactivation");
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET, id, null, avant, enregistre, motif);
            journalAcces.changement(TypeEvenementAcces.DESACTIVATION_COMPTE, id, motif, null);
            return enregistre;
        });
        serviceDroits.invalider(desactive.email());
        return lire(id);
    }

    public CompteDto reactiver(String id) {
        Compte reactive = executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            Compte compte = charger(id);
            interdireAutoModification(auteur, compte);
            if (compte.isActif()) {
                return compte;
            }
            controlerAttributionReservee(auteur, List.of(), profilsDe(compte.getProfilIds()));
            Compte avant = copie(compte);
            compte.setActif(true);
            compte.setMotifDesactivation(null);
            compte.setDesactivationProgrammeeLe(null);
            Compte enregistre = compteRepository.save(compte);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, null, avant, enregistre, "réactivation");
            journalAcces.changement(TypeEvenementAcces.REACTIVATION_COMPTE, id, null, null);
            return enregistre;
        });
        serviceDroits.invalider(reactive.email());
        return lire(id);
    }

    /** Mot de passe provisoire fixé par l'administration ; changement exigé à la connexion suivante. */
    public CompteDto reinitialiserMotDePasse(String id, String motDePasse) {
        Compte compte = executeur.executer(() -> {
            DroitsEffectifs auteur = auteur();
            Compte c = charger(id);
            interdireAutoModification(auteur, c);
            c.setMotDePasseHash(passwordEncoder.encode(motDePasse));
            c.setMustChangePassword(true);
            Compte enregistre = compteRepository.save(c);
            jetons.revoquerCompte(id, "mot de passe réinitialisé");
            journalAcces.changement(TypeEvenementAcces.REINITIALISATION_MOT_DE_PASSE, id, null, null);
            return enregistre;
        });
        tentativeRepository.findById(compte.email()).ifPresent(t -> {
            t.setVerrouilleJusqua(null);
            t.setEchecs(0);
            tentativeRepository.save(t);
        });
        serviceDroits.invalider(compte.email());
        return lire(id);
    }

    // ─── Garde-fous ─────────────────────────────────────────────────────────────────────────

    private DroitsEffectifs auteur() {
        String email = currentUserProvider.currentEmail();
        return serviceDroits.pourEmail(email).filter(DroitsEffectifs::actif)
                .orElseThrow(() -> new AccessDeniedException("Compte inactif"));
    }

    private static void interdireAutoModification(DroitsEffectifs auteur, Compte cible) {
        if (Objects.equals(auteur.compteId(), cible.getId())) {
            throw GardeFouComptesException.autoModification();
        }
    }

    /**
     * Attribuer ou retirer DIRECTION, ADMIN ou un profil porteur d'un droit sensible : réservé à un
     * compte DIRECTION. Seuls les profils qui changent comptent.
     */
    static void controlerAttributionReservee(DroitsEffectifs auteur, List<Profil> anciens, List<Profil> nouveaux) {
        if (auteur.aLeProfil(Profil.DIRECTION)) {
            return;
        }
        Set<String> idsAvant = new HashSet<>(anciens.stream().map(Profil::getId).toList());
        Set<String> idsApres = new HashSet<>(nouveaux.stream().map(Profil::getId).toList());
        List<Profil> changes = new ArrayList<>();
        anciens.stream().filter(p -> !idsApres.contains(p.getId())).forEach(changes::add);
        nouveaux.stream().filter(p -> !idsAvant.contains(p.getId())).forEach(changes::add);
        if (changes.stream().anyMatch(GestionComptesService::reserve)) {
            throw GardeFouComptesException.reserveDirection();
        }
    }

    /** DIRECTION, ADMIN, ou un profil qui porte au moins un droit sensible. */
    public static boolean reserve(Profil p) {
        return Profil.DIRECTION.equals(p.getCode()) || Profil.ADMIN.equals(p.getCode())
                || (p.getDroitsSensibles() != null && !p.getDroitsSensibles().isEmpty());
    }

    /**
     * Contrôle préalable : la cible perdrait DIRECTION (désactivation ou retrait) alors qu'aucun
     * autre compte DIRECTION n'est actif. 409, avant tout autre contrôle : c'est la raison la plus
     * juste du refus, quel que soit l'auteur.
     */
    void controlerDirectionRestante(Compte cible, boolean cibleResteDirection) {
        if (cibleResteDirection) {
            return;
        }
        Profil direction = profilRepository.findByCode(Profil.DIRECTION).orElse(null);
        if (direction == null || cible.getProfilIds() == null || !cible.getProfilIds().contains(direction.getId())) {
            return;
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        boolean autre = compteRepository.findByProfilIdsContainingAndActifTrue(direction.getId()).stream()
                .anyMatch(c -> !c.getId().equals(cible.getId()) && ServiceDroits.estActif(c, aujourdhui));
        if (!autre) {
            throw GardeFouComptesException.derniereDirection();
        }
    }

    /** Au moins un compte DIRECTION actif après le changement (dans la transaction). */
    void verifierDirectionRestante() {
        Profil direction = profilRepository.findByCode(Profil.DIRECTION).orElse(null);
        if (direction == null || !direction.isActif()) {
            throw GardeFouComptesException.derniereDirection();
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        boolean reste = compteRepository.findByProfilIdsContainingAndActifTrue(direction.getId()).stream()
                .anyMatch(c -> ServiceDroits.estActif(c, aujourdhui));
        if (!reste) {
            throw GardeFouComptesException.derniereDirection();
        }
    }

    // ─── Outils ─────────────────────────────────────────────────────────────────────────────

    private Compte charger(String id) {
        return compteRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable : " + id));
    }

    private static void verifierVersion(Compte compte, Long version) {
        if (version != null && !version.equals(compte.getVersion())) {
            throw new OptimisticLockingFailureException("Le compte a été modifié entre-temps : rechargez-le.");
        }
    }

    private List<Profil> profilsActifs(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Profil> l = new ArrayList<>();
        for (String id : new java.util.LinkedHashSet<>(ids)) {
            Profil p = profilRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Profil inconnu : " + id));
            if (!p.isActif()) {
                throw new IllegalArgumentException("Profil désactivé : " + p.getCode());
            }
            l.add(p);
        }
        return l;
    }

    private List<Profil> profilsDe(List<String> ids) {
        return ids == null || ids.isEmpty() ? List.of() : profilRepository.findAllById(ids);
    }

    private List<String> sitesValides(List<String> siteIds) {
        if (siteIds == null) {
            return List.of();
        }
        List<String> l = new ArrayList<>(new java.util.LinkedHashSet<>(siteIds));
        for (String s : l) {
            if (!siteClientRepository.existsById(s)) {
                throw new IllegalArgumentException("Site inconnu : " + s);
            }
        }
        return l;
    }

    private Map<String, Profil> profilsParId() {
        Map<String, Profil> m = new LinkedHashMap<>();
        profilRepository.findAll().forEach(p -> m.put(p.getId(), p));
        return m;
    }

    private CompteDto versDto(Compte c, Map<String, Profil> profils, Map<String, DossierEmploye> fiches) {
        List<String> ids = c.getProfilIds() == null ? List.of() : c.getProfilIds();
        Instant verrou = c.email() == null ? null : tentativeRepository.findById(c.email())
                .map(TentativeConnexion::getVerrouilleJusqua)
                .filter(fin -> fin.isAfter(clock.instant()))
                .orElse(null);
        IdentiteComptes.Identite identite = identiteComptes.de(c, fiches);
        return new CompteDto(c.getId(), c.getEmployeId(), identite.matricule(), c.getType(), c.getModeConnexion(), c.email(),
                identite.prenom(), identite.nom(), identite.poste(), ids,
                ids.stream().map(profils::get).filter(Objects::nonNull).map(Profil::getCode).toList(),
                c.getPerimetre() == null ? List.of() : c.getPerimetre().getSiteIds(),
                c.isActif(), c.getMotifDesactivation(), c.getDateExpiration(), c.getDesactivationProgrammeeLe(),
                c.getDerniereConnexion(), verrou, c.isARelier(), c.isMustChangePassword(),
                DeuxiemeFacteur.numeroDe(c), DeuxiemeFacteur.numeroDe(c) != null,
                doubleAuthentificationExigee(c, profils), c.getVersion());
    }

    /** Un profil actif du compte exige le second facteur (calculé, comme à la connexion). */
    private static boolean doubleAuthentificationExigee(Compte c, Map<String, Profil> profils) {
        return c.getProfilIds() != null && c.getProfilIds().stream().map(profils::get)
                .anyMatch(p -> p != null && p.isActif() && p.isDoubleAuthentification());
    }

    private static List<String> codes(List<Profil> profils) {
        return profils.stream().map(Profil::getCode).toList();
    }

    private static Map<String, Object> details(Object... paires) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < paires.length; i += 2) {
            m.put((String) paires[i], paires[i + 1]);
        }
        return m;
    }

    /** Copie pour le différentiel d'audit (listes copiées : l'original est modifié ensuite). */
    private static Compte copie(Compte c) {
        Compte.Perimetre p = c.getPerimetre() == null ? new Compte.Perimetre()
                : new Compte.Perimetre(new ArrayList<>(c.getPerimetre().getSiteIds()),
                new ArrayList<>(c.getPerimetre().getMagasinIds()));
        return c.toBuilder()
                .profilIds(c.getProfilIds() == null ? new ArrayList<>() : new ArrayList<>(c.getProfilIds()))
                .perimetre(p)
                .build();
    }
}
