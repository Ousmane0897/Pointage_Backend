package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Dto.terrain.AlerteDelaiPhyto;
import com.example.Pointage_Cleanic.Enum.terrain.CategoriePhyto;
import com.example.Pointage_Cleanic.Enum.terrain.StatutApplicationPhyto;
import com.example.Pointage_Cleanic.Enum.terrain.TypeAlerteDelai;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.terrain.ApplicationPhyto;
import com.example.Pointage_Cleanic.Dto.terrain.ProduitPhytoDto;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielArticleLecture;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.TerrainConflitException;
import com.example.Pointage_Cleanic.repositories.terrain.ApplicationPhytoRepository;
import com.example.Pointage_Cleanic.repositories.terrain.ProduitPhytoRepository;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PhytosanitaireService {

    private final ProduitPhytoRepository produitRepository;
    private final ReferentielArticleLecture articles;
    private final ApplicationPhytoRepository applicationRepository;
    private final MongoTemplate mongoTemplate;
    private final ReferentielRhService referentielRh;
    private final SiteClientService siteService;
    private final CompteurTerrainService compteur;
    private final RegistrePhytoPdfService pdfService;

    // ───────────────────────── Produits ─────────────────────────

    /** Familles d'article admises pour un produit phyto (lot 1 / 1e, Q-e3). */
    public static final Set<String> FAMILLES_PHYTO = ReferentielArticleLecture.FAMILLES_PHYTO;
    static final int MOTIF_MINIMUM = 10;

    public List<ProduitPhytoDto> listProduits() {
        return completer(produitRepository.findAll()).stream().map(ProduitPhytoDto::de).toList();
    }

    public ProduitPhytoDto getProduit(String id) {
        return ProduitPhytoDto.de(loadProduitOrThrow(id));
    }

    public ProduitPhytoDto createProduit(ProduitPhytoDto dto) {
        if (dto.getNumeroHomologation() == null || dto.getNumeroHomologation().isBlank()) {
            throw new IllegalArgumentException("numeroHomologation obligatoire");
        }
        if (produitRepository.existsByNumeroHomologation(dto.getNumeroHomologation())) {
            throw new TerrainConflitException("Numéro d'homologation déjà utilisé : " + dto.getNumeroHomologation());
        }
        controlerArticle(dto.getArticleId(), null);
        ProduitPhytosanitaire produit = new ProduitPhytosanitaire();
        produit.setArticleId(dto.getArticleId());
        appliquer(dto, produit);
        produit.setActif(true);
        produit.setCreatedAt(LocalDateTime.now());
        return getProduit(produitRepository.save(produit).getId());
    }

    public ProduitPhytoDto updateProduit(String id, ProduitPhytoDto dto) {
        ProduitPhytosanitaire entity = loadProduitOrThrow(id);
        if (dto.getNumeroHomologation() != null
                && !dto.getNumeroHomologation().equals(entity.getNumeroHomologation())
                && produitRepository.existsByNumeroHomologation(dto.getNumeroHomologation())) {
            throw new TerrainConflitException("Numéro d'homologation déjà utilisé : " + dto.getNumeroHomologation());
        }
        if (dto.getArticleId() != null && !dto.getArticleId().equals(entity.getArticleId())) {
            controlerArticle(dto.getArticleId(), id);
            entity.setArticleId(dto.getArticleId());
        }
        appliquer(dto, entity);
        return getProduit(produitRepository.save(entity).getId());
    }

    /** Champs propres au Terrain, saisis dans le formulaire (le nom vient de l'article). */
    private static void appliquer(ProduitPhytoDto dto, ProduitPhytosanitaire p) {
        p.setMatiereActive(dto.getMatiereActive());
        p.setCategorie(dto.getCategorie());
        if (dto.getNumeroHomologation() != null) {
            p.setNumeroHomologation(dto.getNumeroHomologation());
        }
        p.setDoseRecommandee(dto.getDoseRecommandee());
        p.setDelaiReentreeHeures(dto.getDelaiReentreeHeures());
        p.setDelaiAvantNouvelleApplicationJours(dto.getDelaiAvantNouvelleApplicationJours());
        p.setFdsUrl(dto.getFdsUrl());
    }

    /**
     * Article choisi : connu et actif (400 sinon), de famille CONSOMMABLES (400), sans autre
     * produit phyto (409, au plus un par article).
     */
    void controlerArticle(String articleId, String produitId) {
        ProduitStock article = articles.charger(articleId);
        if (!article.isActif()) {
            throw new IllegalArgumentException("Article inactif : " + article.getCode());
        }
        if (!FAMILLES_PHYTO.contains(article.getFamille())) {
            throw new IllegalArgumentException("L'article " + article.getCode()
                    + " n'est pas un consommable (famille " + article.getFamille() + ")");
        }
        Query autre = new Query(Criteria.where("articleId").is(articleId));
        if (produitId != null) {
            autre.addCriteria(Criteria.where("_id").ne(produitId));
        }
        if (mongoTemplate.exists(autre, ProduitPhytosanitaire.class)) {
            throw new TerrainConflitException("L'article " + article.getCode() + " a déjà un produit phytosanitaire");
        }
    }

    /**
     * Un produit phyto ne se supprime pas (lot 1 / 1e, D4) : il se désactive, avec un motif d'au
     * moins {@value #MOTIF_MINIMUM} caractères. Les applications passées gardent leur copie.
     */
    public ProduitPhytoDto desactiverProduit(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        ProduitPhytosanitaire entity = loadProduitOrThrow(id);
        if (entity.isActif()) {
            entity.setActif(false);
            entity.setMotifDesactivation(m);
            produitRepository.save(entity);
        }
        return getProduit(id);
    }

    /** Réactive un produit phyto : son article doit être actif. */
    public ProduitPhytoDto reactiverProduit(String id) {
        ProduitPhytosanitaire entity = loadProduitOrThrow(id);
        if (!entity.isActif()) {
            ProduitStock article = articles.charger(entity.getArticleId());
            if (!article.isActif()) {
                throw new IllegalArgumentException("Article inactif : " + article.getCode() + ". Réactivez-le d'abord au Stock.");
            }
            entity.setActif(true);
            entity.setMotifDesactivation(null);
            produitRepository.save(entity);
        }
        return getProduit(id);
    }

    /** Pose le nom et le code depuis les articles, lus en une requête. */
    private List<ProduitPhytosanitaire> completer(List<ProduitPhytosanitaire> produits) {
        Map<String, ProduitStock> parId = articles.articles(produits.stream().map(ProduitPhytosanitaire::getArticleId).toList());
        for (ProduitPhytosanitaire p : produits) {
            ProduitStock a = p.getArticleId() == null ? null : parId.get(p.getArticleId());
            // Pas encore rattaché (cas en attente de la migration 0044) : ancien nom montré.
            p.setNomCommercial(a == null ? p.getNomCommercialOrigine() : a.getLibelle());
            p.setArticleCode(a == null ? null : a.getCode());
            // 1f : le fournisseur est celui de l'article ; l'ancien texte ne s'affiche qu'à défaut.
            p.setFournisseurId(a == null ? null : a.getFournisseurPrincipalId());
            p.setFournisseur(a != null && a.getFournisseurPrincipal() != null
                    ? a.getFournisseurPrincipal() : p.getFournisseurOrigine());
        }
        return produits;
    }

    private ProduitPhytosanitaire loadProduitOrThrow(String id) {
        ProduitPhytosanitaire p = produitRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produit phytosanitaire introuvable : " + id));
        completer(List.of(p));
        return p;
    }

    // ───────────────────────── Applications ─────────────────────────

    public PageResponse<ApplicationPhyto> listApplications(int page, int size, LocalDate dateDebut, LocalDate dateFin,
                                                           String siteId, String employeId, String produitId,
                                                           CategoriePhyto categorie, StatutApplicationPhyto statut) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("dateApplication").descending());
        Query query = new Query().with(pageable);
        if (dateDebut != null) query.addCriteria(Criteria.where("dateApplication").gte(dateDebut.atStartOfDay()));
        if (dateFin != null) query.addCriteria(Criteria.where("dateApplication").lte(dateFin.atTime(LocalTime.MAX)));
        if (siteId != null && !siteId.isBlank()) query.addCriteria(Criteria.where("siteId").is(siteId));
        if (employeId != null && !employeId.isBlank()) query.addCriteria(Criteria.where("employeId").is(employeId));
        if (produitId != null && !produitId.isBlank()) query.addCriteria(Criteria.where("produitId").is(produitId));
        if (statut != null) query.addCriteria(Criteria.where("statut").is(statut));
        if (categorie != null) {
            List<String> ids = produitRepository.findByCategorie(categorie).stream()
                    .map(ProduitPhytosanitaire::getId).toList();
            query.addCriteria(Criteria.where("produitId").in(ids));
        }

        List<ApplicationPhyto> results = mongoTemplate.find(query, ApplicationPhyto.class);
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), ApplicationPhyto.class);
        return new PageResponse<>(results, total);
    }

    public List<ApplicationPhyto> applicationsPeriode(LocalDate dateDebut, LocalDate dateFin) {
        return applicationRepository.findByDateApplicationBetween(
                dateDebut.atStartOfDay(), dateFin.atTime(LocalTime.MAX));
    }

    public ApplicationPhyto getApplication(String id) {
        return loadApplicationOrThrow(id);
    }

    public ApplicationPhyto createApplication(ApplicationPhyto application) {
        application.setId(null);
        denormaliserApplication(application);
        application.setNumero(compteur.genererNumeroApplication(LocalDate.now()));
        if (application.getDateApplication() == null) {
            application.setDateApplication(LocalDateTime.now());
        }
        if (application.getStatut() == null) {
            application.setStatut(StatutApplicationPhyto.PLANIFIEE);
        }
        LocalDateTime now = LocalDateTime.now();
        application.setCreatedAt(now);
        application.setUpdatedAt(now);
        return applicationRepository.save(application);
    }

    public ApplicationPhyto updateApplication(String id, ApplicationPhyto patch) {
        ApplicationPhyto entity = loadApplicationOrThrow(id);
        patch.setId(entity.getId());
        patch.setNumero(entity.getNumero());
        patch.setCreatedAt(entity.getCreatedAt());
        denormaliserApplication(patch);
        patch.setUpdatedAt(LocalDateTime.now());
        return applicationRepository.save(patch);
    }

    public void deleteApplication(String id) {
        applicationRepository.delete(loadApplicationOrThrow(id));
    }

    private void denormaliserApplication(ApplicationPhyto application) {
        DossierEmploye employe = referentielRh.valideEtCharge(application.getEmployeId());
        application.setEmployeMatricule(employe.getMatricule());
        application.setEmployeNom(ReferentielRhService.nomComplet(employe));

        SiteClient site = siteService.loadOrThrow(application.getSiteId());
        application.setSiteCode(site.getCode());
        application.setSiteNom(site.getNom());

        ProduitPhytosanitaire produit = loadProduitOrThrow(application.getProduitId());
        application.setProduitNomCommercial(produit.getNomCommercial());
        application.setProduitNumeroHomologation(produit.getNumeroHomologation());

        // Délais réglementaires calculés depuis la date d'application
        LocalDateTime base = application.getDateApplication() == null
                ? LocalDateTime.now() : application.getDateApplication();
        if (produit.getDelaiReentreeHeures() != null) {
            application.setDateFinReentree(base.plusHours(produit.getDelaiReentreeHeures()));
        }
        if (produit.getDelaiAvantNouvelleApplicationJours() != null) {
            application.setDateProchaineApplicationAutorisee(
                    base.plusDays(produit.getDelaiAvantNouvelleApplicationJours()));
        }
    }

    private ApplicationPhyto loadApplicationOrThrow(String id) {
        return applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Application phytosanitaire introuvable : " + id));
    }

    // ───────────────────────── Alertes délais ─────────────────────────

    public List<AlerteDelaiPhyto> alertesDelais() {
        LocalDateTime now = LocalDateTime.now();
        List<AlerteDelaiPhyto> alertes = new ArrayList<>();
        for (ApplicationPhyto a : applicationRepository.findByStatut(StatutApplicationPhyto.EFFECTUEE)) {
            if (a.getDateFinReentree() != null && now.isBefore(a.getDateFinReentree())) {
                alertes.add(construireAlerte(a, TypeAlerteDelai.REENTREE_ACTIVE, a.getDateFinReentree(), now));
            }
            if (a.getDateProchaineApplicationAutorisee() != null
                    && now.isBefore(a.getDateProchaineApplicationAutorisee())) {
                alertes.add(construireAlerte(a, TypeAlerteDelai.NOUVELLE_APPLICATION_INTERDITE,
                        a.getDateProchaineApplicationAutorisee(), now));
            }
        }
        return alertes;
    }

    private AlerteDelaiPhyto construireAlerte(ApplicationPhyto a, TypeAlerteDelai type,
                                              LocalDateTime contrainte, LocalDateTime now) {
        return AlerteDelaiPhyto.builder()
                .applicationId(a.getId())
                .type(type)
                .siteId(a.getSiteId())
                .siteNom(a.getSiteNom())
                .zoneTraitee(a.getZoneTraitee() == null ? null : a.getZoneTraitee().getLibelle())
                .produitNom(a.getProduitNomCommercial())
                .dateFinContrainte(contrainte)
                .heuresRestantes(Math.max(0, Duration.between(now, contrainte).toHours()))
                .build();
    }

    // ───────────────────────── Registre PDF ─────────────────────────

    public byte[] registrePdf(LocalDate dateDebut, LocalDate dateFin) {
        return pdfService.generer(applicationsPeriode(dateDebut, dateFin), dateDebut, dateFin);
    }
}