package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Dto.terrain.AlerteMaintenance;
import com.example.Pointage_Cleanic.Enum.terrain.NiveauAlerteMaintenance;
import com.example.Pointage_Cleanic.Enum.terrain.StatutMateriel;
import com.example.Pointage_Cleanic.Enum.terrain.TypeEvenementMateriel;
import com.example.Pointage_Cleanic.Enum.terrain.TypeMateriel;
import com.example.Pointage_Cleanic.entities.terrain.EvenementMateriel;
import com.example.Pointage_Cleanic.entities.terrain.MaintenanceProgrammee;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.ReferentielArticleException;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielArticleLecture;
import com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.TerrainConflitException;
import com.example.Pointage_Cleanic.repositories.terrain.EvenementMaterielRepository;
import com.example.Pointage_Cleanic.repositories.terrain.MaintenanceProgrammeeRepository;
import com.example.Pointage_Cleanic.repositories.terrain.MaterielRepository;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielEmployeLecture;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class MaterielService {

    public static final String FAMILLE_MATERIEL = ReferentielArticleLecture.FAMILLE_MATERIEL;
    static final int MOTIF_MINIMUM = 10;

    private final MaterielRepository repository;
    private final EvenementMaterielRepository evenementRepository;
    private final MaintenanceProgrammeeRepository maintenanceRepository;
    private final MongoTemplate mongoTemplate;
    private final SiteClientService siteService;
    private final ReferentielEmployeLecture referentielEmploye;
    private final ReferentielArticleLecture articles;
    private final ProtectionChampsSensibles protection;

    // ───────────────────────── CRUD ─────────────────────────

    public PageResponse<Materiel> list(int page, int size, String q, TypeMateriel type,
                                       StatutMateriel statut, String siteAffecteId) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("nom").ascending());
        Query query = new Query().with(pageable);
        if (q != null && !q.isBlank()) {
            String regex = ".*" + Pattern.quote(q) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("code").regex(regex, "i"),
                    Criteria.where("nom").regex(regex, "i"),
                    Criteria.where("numeroSerie").regex(regex, "i")
            ));
        }
        if (type != null) query.addCriteria(Criteria.where("type").is(type));
        if (statut != null) {
            query.addCriteria(Criteria.where("statut").is(statut));
        } else {
            // les unités réformées n'apparaissent que sur demande (statut=REFORME)
            query.addCriteria(Criteria.where("statut").ne(StatutMateriel.REFORME));
        }
        if (siteAffecteId != null && !siteAffecteId.isBlank())
            query.addCriteria(Criteria.where("siteAffecteId").is(siteAffecteId));

        List<Materiel> results = mongoTemplate.find(query, Materiel.class);
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), Materiel.class);
        return new PageResponse<>(results, total);
    }

    public Materiel getById(String id) {
        return loadOrThrow(id);
    }

    public Materiel create(Materiel materiel) {
        materiel.setId(null);
        controlerArticle(materiel.getArticleId());
        protection.proteger(materiel, null);
        if (materiel.getCode() != null && repository.existsByCode(materiel.getCode())) {
            throw new TerrainConflitException("Code matériel déjà utilisé : " + materiel.getCode());
        }
        if (materiel.getStatut() == null) {
            materiel.setStatut(StatutMateriel.EN_SERVICE);
        }
        if (materiel.getStatut() == StatutMateriel.REFORME) {
            throw new IllegalArgumentException("Une unité ne se crée pas réformée");
        }
        LocalDateTime now = LocalDateTime.now();
        materiel.setCreatedAt(now);
        materiel.setUpdatedAt(now);
        return repository.save(materiel);
    }

    /**
     * Modification de la fiche. Une unité ancienne sans article ne se modifie plus tant qu'aucun
     * article n'est donné (422 {@code ARTICLE_REQUIS}, écart E1 corrigé le 14/12) ; les opérations
     * courantes (affecter, panne, maintenance) restent possibles. Le statut et le motif de mise hors
     * service ne changent que par les routes dédiées.
     */
    public Materiel update(String id, Materiel patch) {
        Materiel entity = loadOrThrow(id);
        if (patch.getArticleId() == null || patch.getArticleId().isBlank()) {
            if (entity.getArticleId() == null) {
                throw ReferentielArticleException.articleRequis("L'unité " + entity.getCode()
                        + " n'a pas encore d'article : choisissez l'article du catalogue (famille matériel)"
                        + " avant de modifier sa fiche.");
            }
            patch.setArticleId(entity.getArticleId());
        } else if (!patch.getArticleId().equals(entity.getArticleId())) {
            controlerArticle(patch.getArticleId());
        }
        protection.proteger(patch, entity);
        patch.setMotifDesactivation(entity.getMotifDesactivation());
        if (entity.getStatut() == StatutMateriel.REFORME) {
            patch.setStatut(StatutMateriel.REFORME); // ne sort de la réforme que par /reactiver
        } else if (patch.getStatut() == StatutMateriel.REFORME) {
            throw new IllegalArgumentException("Le retrait du parc se fait par /desactiver, avec un motif");
        } else if (patch.getStatut() == null) {
            patch.setStatut(entity.getStatut());
        }
        if (patch.getCode() != null && !patch.getCode().equals(entity.getCode())
                && repository.existsByCode(patch.getCode())) {
            throw new TerrainConflitException("Code matériel déjà utilisé : " + patch.getCode());
        }
        patch.setId(entity.getId());
        patch.setCreatedAt(entity.getCreatedAt());
        patch.setUpdatedAt(LocalDateTime.now());
        return repository.save(patch);
    }

    /** Article d'une unité : connu et actif (400 sinon), de famille MATERIEL (400). */
    void controlerArticle(String articleId) {
        ProduitStock article = articles.charger(articleId);
        if (!article.isActif()) {
            throw new IllegalArgumentException("Article inactif : " + article.getCode());
        }
        if (!FAMILLE_MATERIEL.equals(article.getFamille())) {
            throw new IllegalArgumentException("L'article " + article.getCode()
                    + " n'est pas du matériel (famille " + article.getFamille() + ")");
        }
    }

    /**
     * Une unité ne se supprime pas (lot 1 / 1e, D4) : elle est retirée du parc ({@code REFORME},
     * distinct de {@code HORS_SERVICE} qui signifie en panne, ajustement du 15/12), avec un motif
     * d'au moins {@value #MOTIF_MINIMUM} caractères ; son historique reste et reçoit un événement
     * {@code REFORME}. Sans effet si déjà réformée.
     */
    public Materiel desactiver(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        Materiel materiel = loadOrThrow(id);
        if (materiel.getStatut() == StatutMateriel.REFORME) {
            return materiel;
        }
        materiel.setStatut(StatutMateriel.REFORME);
        materiel.setMotifDesactivation(m);
        materiel.setUpdatedAt(LocalDateTime.now());
        evenement(id, TypeEvenementMateriel.REFORME, m);
        return repository.save(materiel);
    }

    /** Remet une unité réformée dans le parc, en service. */
    public Materiel reactiver(String id) {
        Materiel materiel = loadOrThrow(id);
        if (materiel.getStatut() != StatutMateriel.REFORME) {
            return materiel;
        }
        materiel.setStatut(StatutMateriel.EN_SERVICE);
        materiel.setMotifDesactivation(null);
        materiel.setUpdatedAt(LocalDateTime.now());
        evenement(id, TypeEvenementMateriel.RETOUR_AU_PARC, "Retour au parc");
        return repository.save(materiel);
    }

    private void evenement(String materielId, TypeEvenementMateriel type, String description) {
        evenementRepository.save(EvenementMateriel.builder().materielId(materielId).type(type)
                .date(LocalDateTime.now()).description(description).createdAt(LocalDateTime.now()).build());
    }

    /** Une unité réformée n'est plus affectée, déclarée en panne ni maintenue (409). */
    private static void exigerDansLeParc(Materiel materiel) {
        if (materiel.getStatut() == StatutMateriel.REFORME) {
            throw new TerrainConflitException("L'unité " + materiel.getCode()
                    + " est réformée (retirée du parc) : remettez-la dans le parc d'abord.");
        }
    }

    // ───────────────────────── Événements ─────────────────────────

    public Materiel affecter(String materielId, String siteId, String commentaire) {
        Materiel materiel = loadOrThrow(materielId);
        exigerDansLeParc(materiel);
        SiteClient site = siteService.loadOrThrow(siteId);
        String siteAvant = materiel.getSiteAffecteId();

        evenementRepository.save(EvenementMateriel.builder()
                .materielId(materielId)
                .type(TypeEvenementMateriel.AFFECTATION)
                .date(LocalDateTime.now())
                .description(commentaire != null ? commentaire : "Affectation au site " + site.getNom())
                .siteAvantId(siteAvant)
                .siteApresId(siteId)
                .createdAt(LocalDateTime.now())
                .build());

        materiel.setSiteAffecteId(siteId);
        materiel.setSiteAffecteNom(site.getNom());
        materiel.setUpdatedAt(LocalDateTime.now());
        return repository.save(materiel);
    }

    public List<EvenementMateriel> historique(String materielId) {
        loadOrThrow(materielId);
        return evenementRepository.findByMaterielIdOrderByDateDesc(materielId);
    }

    public EvenementMateriel panne(String materielId, String description) {
        Materiel materiel = loadOrThrow(materielId);
        exigerDansLeParc(materiel);
        materiel.setStatut(StatutMateriel.EN_PANNE);
        materiel.setUpdatedAt(LocalDateTime.now());
        repository.save(materiel);

        return evenementRepository.save(EvenementMateriel.builder()
                .materielId(materielId)
                .type(TypeEvenementMateriel.PANNE)
                .date(LocalDateTime.now())
                .description(description)
                .resolu(false)
                .createdAt(LocalDateTime.now())
                .build());
    }

    public EvenementMateriel maintenance(String materielId, EvenementMateriel evenement) {
        Materiel materiel = loadOrThrow(materielId);
        exigerDansLeParc(materiel);

        evenement.setId(null);
        evenement.setMaterielId(materielId);
        if (evenement.getType() == null) {
            evenement.setType(TypeEvenementMateriel.MAINTENANCE_PROGRAMMEE);
        }
        if (evenement.getDate() == null) {
            evenement.setDate(LocalDateTime.now());
        }
        evenement.setCreatedAt(LocalDateTime.now());
        Optional<DossierEmploye> technicien = technicien(evenement.getTechnicienEmployeId());
        evenement.setTechnicienEmployeId(technicien.map(DossierEmploye::getId).orElse(null));
        evenement.setTechnicienNom(technicien.map(ReferentielEmployeLecture::nomComplet).orElse(null));
        EvenementMateriel saved = evenementRepository.save(evenement);

        LocalDate derniere = evenement.getDate().toLocalDate();
        materiel.setDerniereMaintenance(derniere);
        if (materiel.getIntervalleMaintenanceJours() != null) {
            materiel.setProchaineMaintenance(derniere.plusDays(materiel.getIntervalleMaintenanceJours()));
        }
        materiel.setUpdatedAt(LocalDateTime.now());
        repository.save(materiel);
        return saved;
    }

    // ───────────────────────── Maintenance programmée ─────────────────────────

    public List<MaintenanceProgrammee> listMaintenances(LocalDate dateDebut, LocalDate dateFin) {
        return maintenanceRepository.findByDateProgrammeeBetween(dateDebut, dateFin);
    }

    public MaintenanceProgrammee creerMaintenance(MaintenanceProgrammee maintenance) {
        maintenance.setId(null);
        if (maintenance.getMaterielId() != null) {
            repository.findById(maintenance.getMaterielId()).ifPresent(m -> {
                exigerDansLeParc(m);
                maintenance.setMaterielNom(m.getNom());
            });
        }
        Optional<DossierEmploye> technicien = technicien(maintenance.getTechnicienEmployeId());
        maintenance.setTechnicienEmployeId(technicien.map(DossierEmploye::getId).orElse(null));
        maintenance.setTechnicienNom(technicien.map(ReferentielEmployeLecture::nomComplet).orElse(null));
        return maintenanceRepository.save(maintenance);
    }

    /**
     * Technicien facultatif (1d-2) : fiche du Personnel de n'importe quel département (400 si
     * l'id est inconnu), vide si aucun id n'est envoyé.
     */
    private Optional<DossierEmploye> technicien(String employeId) {
        if (employeId == null || employeId.isBlank()) return Optional.empty();
        return Optional.of(referentielEmploye.charger(employeId));
    }

    // ───────────────────────── Alertes maintenance ─────────────────────────

    public List<AlerteMaintenance> alertes() {
        LocalDate today = LocalDate.now();
        List<AlerteMaintenance> alertes = new ArrayList<>();
        for (Materiel m : repository.findAll()) {
            if (m.getProchaineMaintenance() == null || m.getStatut() == StatutMateriel.REFORME) continue;
            long joursRestants = ChronoUnit.DAYS.between(today, m.getProchaineMaintenance());
            if (joursRestants > 30) continue;

            NiveauAlerteMaintenance niveau;
            if (joursRestants < 0) {
                niveau = NiveauAlerteMaintenance.CRITIQUE;
            } else if (joursRestants <= 7) {
                niveau = NiveauAlerteMaintenance.ATTENTION;
            } else {
                niveau = NiveauAlerteMaintenance.INFO;
            }
            alertes.add(AlerteMaintenance.builder()
                    .materielId(m.getId())
                    .materielCode(m.getCode())
                    .materielNom(m.getNom())
                    .prochaineMaintenance(m.getProchaineMaintenance())
                    .joursRestants(joursRestants)
                    .niveau(niveau)
                    .build());
        }
        return alertes;
    }

    public Materiel loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matériel introuvable : " + id));
    }
}