package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rh.CategorieProfessionnelleDto;
import com.example.Pointage_Cleanic.Dto.rh.VersionGrilleDto;
import com.example.Pointage_Cleanic.Dto.rh.VersionGrilleRequest;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.rh.RegimeIpres;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.Mapper.rh.CategorieProfessionnelleMapper;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import com.example.Pointage_Cleanic.exception.ParametreException;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.rh.CategorieProfessionnelleRepository;
import com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.parametres.VerrouPeriodePaie;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Grille des salaires (lot 1 / 1f, D8, §3.5).
 * <ul>
 *   <li>Rémunération (salaire de base, primes, indemnités) en versions datées : règles de
 *       {@code ParametreService} pour la paie (1er d'un mois, jamais passée hors migration, mois
 *       d'un bulletin validé verrouillé, annulation d'une version future seulement, motif ≥ 10).</li>
 *   <li>Le {@code PUT} ne touche que libellé, description, régime IPRES, taux AT/MP, prêts, avances
 *       et retenues, sous verrou optimiste ; une rémunération différente envoyée par le {@code PUT}
 *       est refusée (400), elle passe par une version.</li>
 *   <li>Pas de suppression : désactivation motivée, 409 {@code GRILLE_UTILISEE} si un employé actif
 *       porte la grille ou si un bulletin en brouillon la cite.</li>
 *   <li>Liste : recherche côté serveur, 200 grilles au plus.</li>
 * </ul>
 * Toute écriture en transaction ({@link ExecuteurTransactionnel}), tracée au journal d'audit
 * (rémunération masquée).
 */
@Service
@RequiredArgsConstructor
public class CategorieProfessionnelleService {

    static final String OBJET = "GRILLE_SALARIALE";
    static final int PLAFOND_LISTE = 200;
    static final int MOTIF_MINIMUM = 10;
    public static final List<StatutDossierEmploye> EMPLOYES_ACTIFS = List.of(StatutDossierEmploye.ACTIF,
            StatutDossierEmploye.EN_PERIODE_ESSAI, StatutDossierEmploye.SUSPENDU);

    private final CategorieProfessionnelleRepository categorieProfessionnelleRepository;
    private final CategorieProfessionnelleMapper categorieProfessionnelleMapper;
    private final ProtectionChampsSensibles protection;
    private final MongoTemplate mongoTemplate;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journalAudit;
    private final CurrentUserProvider currentUserProvider;
    private final ObjectProvider<VerrouPeriodePaie> verrouPaie;
    private final Clock clock;

    // ------------------------------------------------------------------ lecture

    public CategorieProfessionnelleDto getById(String id) {
        return getById(id, null);
    }

    public CategorieProfessionnelleDto getById(String id, LocalDate date) {
        return versDto(charger(id), date);
    }

    public List<CategorieProfessionnelleDto> getAll(String q, RegimeIpres regimeIpres, Boolean actif) {
        return getAll(q, regimeIpres, actif, null);
    }

    public List<CategorieProfessionnelleDto> getAll(String q, RegimeIpres regimeIpres, Boolean actif, LocalDate date) {
        Criteria c = new Criteria();
        if (actif != null) {
            c = c.and("actif").is(actif);
        }
        if (regimeIpres != null) {
            c = c.and("regimeIpres").is(regimeIpres);
        }
        if (q != null && !q.isBlank()) {
            String motif = Pattern.quote(q.strip());
            c = c.orOperator(Criteria.where("code").regex(motif, "i"), Criteria.where("libelle").regex(motif, "i"));
        }
        Query query = new Query(c).with(Sort.by("code")).limit(PLAFOND_LISTE);
        return mongoTemplate.find(query, CategorieProfessionnelle.class).stream().map(g -> versDto(g, date)).toList();
    }

    // ------------------------------------------------------------------ écriture

    public CategorieProfessionnelleDto create(CategorieProfessionnelleDto dto) {
        if (dto.getCode() == null || dto.getCode().isBlank()) {
            throw new IllegalArgumentException("Le code de la catégorie est requis.");
        }
        String code = dto.getCode().strip();
        if (categorieProfessionnelleRepository.existsByCode(code)) {
            throw new IllegalArgumentException("Une catégorie avec le code '" + code + "' existe déjà.");
        }
        protection.proteger(dto, null);
        LocalDate dateEffet = dto.getDateEffet() != null ? dto.getDateEffet() : premiereDateLibre();
        controlerDateEffet(dateEffet);
        CategorieProfessionnelle cree = executeur.executer(() -> {
            CategorieProfessionnelle entity = categorieProfessionnelleMapper.toEntity(dto);
            entity.setCode(code);
            entity.setActif(true);
            entity.setVersions(new ArrayList<>(List.of(nouvelleVersion(1, dateEffet, dto.getSalaireBase(),
                    dto.getPrimes(), dto.getIndemnites(), "Création de la grille"))));
            entity.setDateCreation(clock.instant());
            entity.setDateModification(clock.instant());
            CategorieProfessionnelle sauve = categorieProfessionnelleRepository.save(entity);
            journalAudit.enregistrer(ActionAudit.CREATION, OBJET, sauve.getId(), sauve.getCode(), null, sauve, null);
            return sauve;
        });
        return versDto(cree, null);
    }

    public CategorieProfessionnelleDto update(String id, CategorieProfessionnelleDto dto) {
        CategorieProfessionnelle modifiee = executeur.executer(() -> {
            CategorieProfessionnelle existing = charger(id);
            verifierVersion(dto.getVersion(), existing);
            CategorieProfessionnelleDto actuelle = versDto(existing, null);
            protection.proteger(dto, actuelle);
            exigerInchangee(dto.getSalaireBase(), actuelle.getSalaireBase(), "Le salaire de base");
            exigerInchangee(dto.getPrimes(), actuelle.getPrimes(), "Les primes");
            exigerInchangee(dto.getIndemnites(), actuelle.getIndemnites(), "Les indemnités");
            CategorieProfessionnelle avant = existing.toBuilder().build();
            categorieProfessionnelleMapper.updateEntityFromDto(dto, existing);
            existing.setDateModification(clock.instant());
            CategorieProfessionnelle sauve = categorieProfessionnelleRepository.save(existing);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, sauve.getCode(), avant, sauve, null);
            return sauve;
        });
        return versDto(modifiee, null);
    }

    /** Nouvelle version datée de la rémunération. */
    public CategorieProfessionnelleDto programmerVersion(String id, VersionGrilleRequest r) {
        String motif = motif(r.getMotif());
        protection.proteger(r, null);
        if (r.getSalaireBase() == null || r.getSalaireBase() < 0) {
            throw new IllegalArgumentException("Le salaire de base de la version est obligatoire (FCFA, positif).");
        }
        controlerDateEffet(r.getDateEffet());
        CategorieProfessionnelle modifiee = executeur.executer(() -> {
            CategorieProfessionnelle g = charger(id);
            if (!g.isActif()) {
                throw new IllegalArgumentException("Grille désactivée : réactivez-la avant de programmer une version.");
            }
            boolean memeDate = g.getVersions().stream()
                    .anyMatch(v -> !v.isAnnulee() && r.getDateEffet().equals(v.getDateEffet()));
            if (memeDate) {
                throw ParametreException.doublon("Une version prend déjà effet le " + r.getDateEffet()
                        + " : annulez-la avant d'en programmer une autre à cette date.");
            }
            CategorieProfessionnelle avant = copie(g);
            int numero = g.getVersions().stream().mapToInt(VersionGrille::getNumero).max().orElse(0) + 1;
            g.getVersions().add(nouvelleVersion(numero, r.getDateEffet(), r.getSalaireBase(), r.getPrimes(),
                    r.getIndemnites(), motif));
            g.setDateModification(clock.instant());
            CategorieProfessionnelle sauve = categorieProfessionnelleRepository.save(g);
            journalAudit.enregistrer(ActionAudit.PARAMETRE, OBJET, id, sauve.getCode(), avant, sauve,
                    "Version " + numero + " au " + r.getDateEffet() + " : " + motif);
            return sauve;
        });
        return versDto(modifiee, null);
    }

    /** Annulation d'une version future (409 {@code VERSION_EN_VIGUEUR} si elle est atteinte ou déjà annulée). */
    public CategorieProfessionnelleDto annulerVersion(String id, int numero, String motifSaisi) {
        String motif = motif(motifSaisi);
        CategorieProfessionnelle modifiee = executeur.executer(() -> {
            CategorieProfessionnelle g = charger(id);
            VersionGrille v = g.getVersions().stream().filter(x -> x.getNumero() == numero).findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("Version " + numero + " introuvable"));
            if (v.isAnnulee()) {
                throw ParametreException.versionEnVigueur("Cette version est déjà annulée.");
            }
            if (!v.getDateEffet().isAfter(aujourdhui())) {
                throw ParametreException.versionEnVigueur("Cette version est déjà en vigueur ("
                        + v.getDateEffet() + ") : programmez-en une nouvelle.");
            }
            CategorieProfessionnelle avant = copie(g);
            v.setAnnulee(true);
            v.setMotifAnnulation(motif);
            v.setAnnuleeParNom(currentUserProvider.currentUserNom());
            v.setAnnuleeLe(clock.instant());
            g.setDateModification(clock.instant());
            CategorieProfessionnelle sauve = categorieProfessionnelleRepository.save(g);
            journalAudit.enregistrer(ActionAudit.ANNULATION, OBJET, id, sauve.getCode(), avant, sauve,
                    "Version " + numero + " annulée : " + motif);
            return sauve;
        });
        return versDto(modifiee, null);
    }

    public CategorieProfessionnelleDto desactiver(String id, String motifSaisi) {
        String motif = motif(motifSaisi);
        CategorieProfessionnelle modifiee = executeur.executer(() -> {
            CategorieProfessionnelle g = charger(id);
            if (!g.isActif()) {
                return g;
            }
            String usage = usage(g.getCode());
            if (usage != null) {
                throw ReferentielTiersException.grilleUtilisee("Grille encore utilisée : " + usage + ".");
            }
            CategorieProfessionnelle avant = copie(g);
            g.setActif(false);
            g.setMotifDesactivation(motif);
            g.setDateModification(clock.instant());
            CategorieProfessionnelle sauve = categorieProfessionnelleRepository.save(g);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET, id, sauve.getCode(), avant, sauve, motif);
            return sauve;
        });
        return versDto(modifiee, null);
    }

    public CategorieProfessionnelleDto reactiver(String id) {
        CategorieProfessionnelle modifiee = executeur.executer(() -> {
            CategorieProfessionnelle g = charger(id);
            if (g.isActif()) {
                return g;
            }
            CategorieProfessionnelle avant = copie(g);
            g.setActif(true);
            g.setMotifDesactivation(null);
            g.setDateModification(clock.instant());
            CategorieProfessionnelle sauve = categorieProfessionnelleRepository.save(g);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, sauve.getCode(), avant, sauve, "réactivation");
            return sauve;
        });
        return versDto(modifiee, null);
    }

    // ------------------------------------------------------------------ règles

    /** Où la grille est encore utilisée, ou {@code null}. */
    private String usage(String code) {
        long employes = mongoTemplate.count(new Query(Criteria.where("categorieCode").is(code)
                .and("statut").in(EMPLOYES_ACTIFS)), DossierEmploye.class);
        if (employes > 0) {
            return employes + " employé(s) actif(s) rattaché(s)";
        }
        long brouillons = mongoTemplate.count(new Query(Criteria.where("categorieCode").is(code)
                .and("statut").is(StatutBulletin.BROUILLON)), BulletinPaie.class);
        return brouillons > 0 ? brouillons + " bulletin(s) en brouillon" : null;
    }

    /** Date d'effet d'une version (1er d'un mois, pas passé, mois sans bulletin validé). */
    void controlerDateEffet(LocalDate dateEffet) {
        if (dateEffet == null) {
            throw ParametreException.invalide("La date d'effet est obligatoire.");
        }
        if (dateEffet.getDayOfMonth() != 1) {
            throw ParametreException.dateEffetPassee("Une version de la grille prend effet le 1er d'un mois.");
        }
        YearMonth mois = YearMonth.from(dateEffet);
        YearMonth courant = YearMonth.from(aujourdhui());
        if (mois.isBefore(courant)) {
            throw ParametreException.dateEffetPassee(
                    "Date d'effet passée : " + dateEffet + ". Seule une migration écrit une version rétroactive.");
        }
        if (mois.equals(courant) && moisVerrouille(courant)) {
            throw ParametreException.dateEffetPassee("Le mois " + courant + " a déjà un bulletin validé : "
                    + "la version prend effet au plus tôt le " + courant.plusMonths(1).atDay(1) + ".");
        }
    }

    /** Date d'effet par défaut d'une grille créée : le mois courant, ou le suivant s'il est verrouillé. */
    private LocalDate premiereDateLibre() {
        YearMonth courant = YearMonth.from(aujourdhui());
        return (moisVerrouille(courant) ? courant.plusMonths(1) : courant).atDay(1);
    }

    private boolean moisVerrouille(YearMonth mois) {
        VerrouPeriodePaie verrou = verrouPaie.getIfAvailable();
        return verrou == null || verrou.estVerrouille(mois);
    }

    private VersionGrille nouvelleVersion(int numero, LocalDate dateEffet, Long salaire,
                                          List<com.example.Pointage_Cleanic.entities.rh.PrimeCategorie> primes,
                                          List<com.example.Pointage_Cleanic.entities.rh.IndemniteCategorie> indemnites,
                                          String motif) {
        return VersionGrille.builder()
                .numero(numero)
                .dateEffet(dateEffet)
                .salaireBase(salaire)
                .primes(primes == null ? new ArrayList<>() : new ArrayList<>(primes))
                .indemnites(indemnites == null ? new ArrayList<>() : new ArrayList<>(indemnites))
                .origine("SAISIE")
                .motif(motif)
                .saisiParCompteId(currentUserProvider.currentUserId())
                .saisiParNom(currentUserProvider.currentUserNom())
                .saisiLe(clock.instant())
                .build();
    }

    private static void exigerInchangee(Object envoye, Object actuel, String libelle) {
        if (envoye != null && !Objects.equals(envoye, actuel)) {
            throw new IllegalArgumentException(libelle + " ne se modifie pas ici : programmez une version datée "
                    + "(POST /api/paie/grille-salariale/{id}/versions).");
        }
    }

    private static void verifierVersion(Long attendue, CategorieProfessionnelle g) {
        if (attendue != null && !attendue.equals(g.getVersion())) {
            throw new OptimisticLockingFailureException("La grille a été modifiée entre-temps : rechargez-la.");
        }
    }

    private static String motif(String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères).");
        }
        return m;
    }

    /** Copie profonde de l'état avant (les versions sont modifiées en place). */
    private static CategorieProfessionnelle copie(CategorieProfessionnelle g) {
        return g.toBuilder().versions(g.getVersions().stream().map(v -> v.toBuilder().build())
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new))).build();
    }

    private CategorieProfessionnelle charger(String id) {
        return categorieProfessionnelleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Catégorie introuvable : " + id));
    }

    private LocalDate aujourdhui() {
        return LocalDate.now(clock);
    }

    private CategorieProfessionnelleDto versDto(CategorieProfessionnelle g, LocalDate date) {
        LocalDate le = date != null ? date : aujourdhui();
        LocalDate aujourdhui = aujourdhui();
        CategorieProfessionnelleDto dto = categorieProfessionnelleMapper.toDto(g);
        VersionGrille enVigueur = g.versionA(le).orElse(null);
        VersionGrille duJour = g.versionA(aujourdhui).orElse(null);
        if (enVigueur != null) {
            dto.setSalaireBase(enVigueur.getSalaireBase());
            dto.setPrimes(enVigueur.getPrimes());
            dto.setIndemnites(enVigueur.getIndemnites());
            dto.setDateEffetEnVigueur(enVigueur.getDateEffet());
        }
        g.prochaineApres(le).ifPresent(v -> dto.setProchaineDateEffet(v.getDateEffet()));
        List<VersionGrilleDto> versions = new ArrayList<>();
        for (VersionGrille v : g.getVersions() == null ? List.<VersionGrille>of() : g.getVersions()) {
            VersionGrilleDto vd = categorieProfessionnelleMapper.toDto(v);
            vd.setEnVigueur(duJour != null && duJour.getNumero() == v.getNumero());
            versions.add(vd);
        }
        dto.setVersions(versions);
        return dto;
    }
}
