package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitBulkRequest;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitBulkResponse;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitDto;
import com.example.Pointage_Cleanic.Enum.stockv2.MotifMouvement;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeMouvement;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import com.example.Pointage_Cleanic.exception.ReferentielArticleException;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.parametres.ListeChoixService;
import com.example.Pointage_Cleanic.services.referentiels.LiensArticle;
import com.example.Pointage_Cleanic.Mapper.stockv2.ProduitStockMapper;
import com.example.Pointage_Cleanic.entities.stockv2.CategorieStock;
import com.example.Pointage_Cleanic.entities.stockv2.MouvementStock;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.stockv2.StockParSite;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.repositories.stockv2.CategorieStockRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.MouvementStockRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.ProduitStockRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.StockParSiteRepository;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProduitStockService {

    private final ProduitStockRepository repository;
    private final HabilitationStock habilitation;
    private final ProduitStockMapper mapper;
    private final ProtectionChampsSensibles protection;
    private final CategorieStockRepository categorieRepository;
    private final StockParSiteRepository stockParSiteRepository;
    private final StockBalanceService balanceService;
    private final MouvementStockRepository mouvementRepository;
    private final CompteurStockService compteurService;
    private final CurrentUserProvider currentUser;
    private final MongoTemplate mongoTemplate;
    private final ExecuteurTransactionnel executeur;
    private final ListeChoixService listesChoix;
    private final JournalAudit journalAudit;
    private final LiensArticle liensArticle;
    private final com.example.Pointage_Cleanic.services.referentiels.ReferentielFournisseurLecture fournisseurs;
    private final com.example.Pointage_Cleanic.services.fichiers.FichierService fichiers;

    /** Liste de choix des 6 familles du CDC §8.1 (1c, ChangeUnit 0023). */
    public static final String LISTE_FAMILLES = "stock.famillesArticles";
    public static final String FAMILLE_MATERIEL = "MATERIEL";
    static final String OBJET_AUDIT = "ARTICLE";
    static final int MOTIF_MINIMUM = 10;

    // ---------------------------------------------------------------- LISTE

    public PageResponse<ProduitDto> list(int page, int size, String q, String famille,
                                         String categorieId, String fournisseur,
                                         Boolean sousSeuil, Boolean actif) {
        return list(page, size, q, famille, categorieId, null, fournisseur, sousSeuil, actif);
    }

    /**
     * Liste des articles ; {@code fournisseurId} (1f) filtre par fiche fournisseur, {@code fournisseur}
     * (texte) reste un filtre sur l'instantané de la raison sociale.
     */
    public PageResponse<ProduitDto> list(int page, int size, String q, String famille,
                                         String categorieId, String fournisseurId, String fournisseur,
                                         Boolean sousSeuil, Boolean actif) {
        Query query = new Query().with(Sort.by("libelle").ascending());
        if (q != null && !q.isBlank()) {
            String regex = ".*" + Pattern.quote(q) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("code").regex(regex, "i"),
                    Criteria.where("libelle").regex(regex, "i"),
                    Criteria.where("fournisseurPrincipal").regex(regex, "i")
            ));
        }
        if (famille != null && !famille.isBlank()) {
            query.addCriteria(Criteria.where("famille").is(famille));
        }
        if (categorieId != null && !categorieId.isBlank()) {
            query.addCriteria(Criteria.where("categorieId").is(categorieId));
        }
        if (fournisseurId != null && !fournisseurId.isBlank()) {
            query.addCriteria(Criteria.where("fournisseurPrincipalId").is(fournisseurId));
        }
        if (fournisseur != null && !fournisseur.isBlank()) {
            query.addCriteria(Criteria.where("fournisseurPrincipal").regex(".*" + Pattern.quote(fournisseur) + ".*", "i"));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }

        List<ProduitStock> matched = mongoTemplate.find(query, ProduitStock.class);

        Map<String, Double> totals = totalsParProduit(matched.stream().map(ProduitStock::getId).toList());
        Map<String, String> categories = libellesCategories(matched);
        Map<String, String> familles = listesChoix.libelles(LISTE_FAMILLES);

        List<ProduitDto> dtos = new ArrayList<>(matched.size());
        for (ProduitStock p : matched) {
            double total = totals.getOrDefault(p.getId(), 0.0);
            if (Boolean.TRUE.equals(sousSeuil) && total > p.getSeuilAlerte()) {
                continue;
            }
            dtos.add(toDto(p, total, categories, familles));
        }

        long totalElements = dtos.size();
        int from = Math.min(Math.max(page, 0) * Math.max(size, 1), dtos.size());
        int to = Math.min(from + size, dtos.size());
        List<ProduitDto> pageContent = from >= to ? List.of() : new ArrayList<>(dtos.subList(from, to));
        return new PageResponse<>(pageContent, totalElements);
    }

    public List<ProduitDto> listActifs() {
        List<ProduitStock> actifs = repository.findByActifTrue();
        Map<String, String> categories = libellesCategories(actifs);
        Map<String, String> familles = listesChoix.libelles(LISTE_FAMILLES);
        return actifs.stream()
                .sorted((a, b) -> safe(a.getLibelle()).compareToIgnoreCase(safe(b.getLibelle())))
                .map(p -> {
                    ProduitDto dto = mapper.toDto(p);
                    dto.setCategorieLibelle(categories.get(p.getCategorieId()));
                    dto.setFamilleLibelle(familles.get(p.getFamille()));
                    return dto;
                })
                .toList();
    }

    public ProduitDto getById(String id) {
        ProduitStock p = loadOrThrow(id);
        return toDto(p, balanceService.quantiteTotale(id), libellesCategories(List.of(p)),
                listesChoix.libelles(LISTE_FAMILLES));
    }

    // ---------------------------------------------------------------- CRUD

    public ProduitDto create(ProduitDto dto, MultipartFile photo, MultipartFile ficheTechnique) throws IOException {
        if (dto.getCode() == null || dto.getCode().isBlank()) {
            throw new IllegalArgumentException("Le code produit est obligatoire");
        }
        if (repository.existsByCode(dto.getCode())) {
            throw new StockConflitException("Code produit déjà utilisé : " + dto.getCode());
        }
        protection.proteger(dto, null);
        ProduitStock entity = mapper.toEntity(dto);
        entity.setId(null);
        entity.setActif(true);
        appliquerFournisseur(entity, null);
        controlerFamille(entity.getFamille());
        controlerNature(entity);
        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setId(new org.bson.types.ObjectId().toHexString());
        ProduitStock saved = enregistrerAvecFichiers(entity,
                fichiers.changement(photo, false, CategorieFichier.PHOTO),
                fichiers.changement(ficheTechnique, false, CategorieFichier.FICHE_TECHNIQUE));
        return toDto(saved, 0.0, libellesCategories(List.of(saved)), listesChoix.libelles(LISTE_FAMILLES));
    }

    public ProduitDto update(String id, ProduitDto dto, MultipartFile photo, MultipartFile ficheTechnique,
                             boolean supprimerPhoto, boolean supprimerFicheTechnique) throws IOException {
        ProduitStock entity = loadOrThrow(id);
        if (dto.getCode() != null && !dto.getCode().equals(entity.getCode())) {
            if (repository.existsByCode(dto.getCode())) {
                throw new StockConflitException("Code produit déjà utilisé : " + dto.getCode());
            }
            entity.setCode(dto.getCode());
        }
        protection.proteger(dto, entity);
        String familleAvant = entity.getFamille();
        String fournisseurAvant = entity.getFournisseurPrincipalId();
        mapper.updateEntityFromDto(dto, entity);
        appliquerFournisseur(entity, fournisseurAvant);
        if (!java.util.Objects.equals(familleAvant, entity.getFamille())) {
            controlerFamille(entity.getFamille());
        }
        controlerNature(entity);
        entity.setUpdatedAt(LocalDateTime.now());
        ProduitStock saved = enregistrerAvecFichiers(entity,
                fichiers.changement(photo, supprimerPhoto, CategorieFichier.PHOTO),
                fichiers.changement(ficheTechnique, supprimerFicheTechnique, CategorieFichier.FICHE_TECHNIQUE));
        return toDto(saved, balanceService.quantiteTotale(id), libellesCategories(List.of(saved)),
                listesChoix.libelles(LISTE_FAMILLES));
    }

    /**
     * Un article ne se supprime pas (lot 1 / 1e, D4) : il se désactive, avec un motif d'au moins
     * {@value #MOTIF_MINIMUM} caractères, tracé au journal d'audit. Refusé (409 {@code ARTICLE_UTILISE})
     * tant qu'il reste du stock ou qu'une fiche active d'un autre module le désigne (règle du 14/12).
     * Sans effet sur un article déjà inactif.
     */
    public ProduitDto desactiver(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        executeur.executer(() -> {
            ProduitStock entity = loadOrThrow(id);
            if (!entity.isActif()) {
                return entity;
            }
            List<String> blocages = new ArrayList<>();
            double quantite = balanceService.quantiteTotale(id);
            if (quantite != 0.0) {
                blocages.add("une quantité en stock de " + quantite);
            }
            blocages.addAll(liensArticle.liensActifs(id));
            if (!blocages.isEmpty()) {
                throw ReferentielArticleException.articleUtilise(
                        "Article " + entity.getCode() + " encore utilisé : " + String.join(" ; ", blocages)
                                + ". Désactivation refusée.");
            }
            ProduitStock avant = entity.toBuilder().build();
            entity.setActif(false);
            entity.setMotifDesactivation(m);
            entity.setUpdatedAt(LocalDateTime.now());
            ProduitStock enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET_AUDIT, id, entity.getCode(), avant, enregistre, m);
            return enregistre;
        });
        return getById(id);
    }

    /** Réactive un article : sa famille doit encore être proposée. */
    public ProduitDto reactiver(String id) {
        executeur.executer(() -> {
            ProduitStock entity = loadOrThrow(id);
            if (entity.isActif()) {
                return entity;
            }
            controlerFamille(entity.getFamille());
            ProduitStock avant = entity.toBuilder().build();
            entity.setActif(true);
            entity.setMotifDesactivation(null);
            entity.setUpdatedAt(LocalDateTime.now());
            ProduitStock enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET_AUDIT, id, entity.getCode(), avant, enregistre,
                    "réactivation");
            return enregistre;
        });
        return getById(id);
    }

    /** Famille obligatoire : un élément de {@code stock.famillesArticles} proposé aujourd'hui (CDC §8.1). */
    void controlerFamille(String famille) {
        if (famille == null || famille.isBlank()) {
            throw new IllegalArgumentException("La famille de l'article est obligatoire");
        }
        if (!listesChoix.estValable(LISTE_FAMILLES, famille, listesChoix.aujourdhui())) {
            throw new IllegalArgumentException("Famille d'article inconnue ou clôturée : " + famille);
        }
    }

    /**
     * Nature (CDC §8.1) : à défaut, DURABLE pour la famille matériel, CONSOMMABLE sinon ; un durable
     * a une durée de vie en mois, un consommable n'en a pas.
     */
    static void controlerNature(ProduitStock entity) {
        if (entity.getNature() == null) {
            entity.setNature(FAMILLE_MATERIEL.equals(entity.getFamille()) ? NatureArticle.DURABLE : NatureArticle.CONSOMMABLE);
        }
        if (entity.getNature() == NatureArticle.DURABLE) {
            if (entity.getDureeVieMois() == null || entity.getDureeVieMois() <= 0) {
                throw new IllegalArgumentException("Durée de vie en mois obligatoire pour un article durable");
            }
        } else {
            entity.setDureeVieMois(null);
        }
        if (entity.getStockSecurite() != null && entity.getStockSecurite() < 0) {
            throw new IllegalArgumentException("Le stock de sécurité ne peut pas être négatif");
        }
    }

    // ---------------------------------------------------------------- 7.6 Valorisation (PATCH dédiés)

    /** Écrit l'override de méthode de valorisation du produit (hors formulaire 7.3). */
    public ProduitDto definirMethodeValorisation(String id,
            com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation methode) {
        ProduitStock entity = loadOrThrow(id);
        entity.setMethodeValorisation(methode);
        entity.setUpdatedAt(LocalDateTime.now());
        repository.save(entity);
        return getById(id);
    }

    /** Écrit le prix de vente unitaire du produit (FCFA, hors formulaire 7.3). */
    public ProduitDto definirPrixVente(String id, Long prixVente) {
        if (prixVente != null && prixVente < 0) {
            throw new IllegalArgumentException("Le prix de vente ne peut pas être négatif");
        }
        ProduitStock entity = loadOrThrow(id);
        protection.exiger(entity, DroitSensible.CA_SITES, "prixVente");
        entity.setPrixVente(prixVente);
        entity.setUpdatedAt(LocalDateTime.now());
        repository.save(entity);
        return getById(id);
    }

    /** Photo de l'article (lot 1 / 1i : GridFS, ou octets d'avant la reprise 0055) ; vide sans photo. */
    public java.util.Optional<FichierService.Contenu> contenuPhoto(ProduitStock p) {
        return fichiers.place(p.getPhotoFichierId(), p.getPhoto(), TypeProprietaireFichier.ARTICLE, CategorieFichier.PHOTO);
    }

    public java.util.Optional<FichierService.Contenu> contenuFicheTechnique(ProduitStock p) {
        return fichiers.place(p.getFicheTechniqueFichierId(), p.getFicheTechnique(), TypeProprietaireFichier.ARTICLE,
                CategorieFichier.FICHE_TECHNIQUE);
    }

    public ProduitStock loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produit introuvable : " + id));
    }

    // ---------------------------------------------------------------- BULK (transactionnel)

    public ProduitBulkResponse importBulk(ProduitBulkRequest request) {
        List<ProduitBulkRequest.LigneImport> lignes =
                request == null || request.getProduits() == null ? List.of() : request.getProduits();
        int total = lignes.size();

        // 1. Pré-validation complète (aucune écriture)
        List<ProduitBulkResponse.BulkError> errors = new ArrayList<>();
        Set<String> codesVus = new HashSet<>();
        for (ProduitBulkRequest.LigneImport l : lignes) {
            valider(l, codesVus, errors);
        }
        if (!errors.isEmpty()) {
            return echec(total, errors);
        }

        // 2. Insertion en une transaction (lot 1 / 1e, D1) : tout ou rien, plus de compensation.
        LocalDateTime now = LocalDateTime.now();
        String utilisateur = currentUser.currentUserNom();
        List<String> createdProduitIds;
        try {
            createdProduitIds = executeur.executer(() -> inserer(lignes, now, utilisateur));
        } catch (RuntimeException ex) {
            return echec(total, List.of(ProduitBulkResponse.BulkError.builder()
                    .message("Échec de l'import, aucune ligne enregistrée : " + ex.getMessage())
                    .build()));
        }

        return ProduitBulkResponse.builder()
                .total(total)
                .inserted(createdProduitIds.size())
                .failed(0)
                .insertedIds(createdProduitIds)
                .errors(List.of())
                .build();
    }

    /** Corps transactionnel de l'import : rejouable en entier par {@link ExecuteurTransactionnel}. */
    private List<String> inserer(List<ProduitBulkRequest.LigneImport> lignes, LocalDateTime now, String utilisateur) {
        List<String> ids = new ArrayList<>();
        Map<String, String> categorieCache = new HashMap<>();
        for (ProduitBulkRequest.LigneImport l : lignes) {
            String categorieId = resoudreCategorie(l.getCategorieLibelle(), categorieCache);

            ProduitStock p = ProduitStock.builder()
                    .code(l.getCode().trim())
                    .libelle(l.getLibelle().trim())
                    .famille(l.getFamille().trim())
                    .nature(l.getNature())
                    .dureeVieMois(l.getDureeVieMois())
                    .categorieId(categorieId)
                    .sousCategorie(l.getSousCategorie())
                    .unite(l.getUnite())
                    .fournisseurPrincipalId(l.getFournisseurPrincipalId())
                    .fournisseurPrincipal(l.getFournisseurPrincipal())
                    .seuilAlerte(l.getSeuilAlerte())
                    .prixUnitaire(l.getPrixUnitaire())
                    .actif(l.getActif() == null || l.getActif())
                    .remarque(l.getRemarque())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            controlerNature(p);
            p = repository.save(p);
            ids.add(p.getId());

            if (l.getStockInitial() != null && l.getStockInitial() != 0.0) {
                MouvementStock mvt = MouvementStock.builder()
                        .reference(compteurService.genererReference("MVT"))
                        .produitId(p.getId())
                        .produitCode(p.getCode())
                        .produitLibelle(p.getLibelle())
                        .unite(p.getUnite())
                        .type(TypeMouvement.ENTREE)
                        .motif(MotifMouvement.AJUSTEMENT)
                        .quantite(l.getStockInitial())
                        .date(LocalDate.now())
                        .utilisateur(utilisateur)
                        .commentaire("Stock initial (import)")
                        .createdAt(now)
                        .build();
                mouvementRepository.save(mvt);
                balanceService.appliquerDelta(p.getId(), null, l.getStockInitial());
            }
        }
        return ids;
    }

    /**
     * Fournisseur principal lu par identifiant (1f, D8) : raison sociale recopiée par le serveur ;
     * un nouveau fournisseur doit être actif ; "" le retire.
     */
    private void appliquerFournisseur(ProduitStock article, String avant) {
        String id = article.getFournisseurPrincipalId();
        if (id == null || id.isBlank()) {
            article.setFournisseurPrincipalId(null);
            if (avant != null || id != null) {
                article.setFournisseurPrincipal(null);
            }
            return;
        }
        id = id.strip();
        article.setFournisseurPrincipalId(id);
        var f = id.equals(avant) ? fournisseurs.charger(id) : fournisseurs.chargerActif(id);
        article.setFournisseurPrincipal(f.getRaisonSociale());
    }

    /** Import : fournisseur par identifiant, sinon raison sociale rattachée à une seule fiche active. */
    private void resoudreFournisseur(ProduitBulkRequest.LigneImport l, Integer numero, String code,
                                     List<ProduitBulkResponse.BulkError> errors) {
        if (l.getFournisseurPrincipalId() != null && !l.getFournisseurPrincipalId().isBlank()) {
            try {
                l.setFournisseurPrincipal(fournisseurs.chargerActif(l.getFournisseurPrincipalId().strip()).getRaisonSociale());
                l.setFournisseurPrincipalId(l.getFournisseurPrincipalId().strip());
            } catch (IllegalArgumentException e) {
                errors.add(erreur(numero, code, "fournisseurPrincipalId", e.getMessage()));
            }
            return;
        }
        if (l.getFournisseurPrincipal() == null || l.getFournisseurPrincipal().isBlank()) {
            l.setFournisseurPrincipal(null);
            return;
        }
        var trouves = fournisseurs.parRaisonSociale(l.getFournisseurPrincipal());
        if (trouves.size() != 1) {
            errors.add(erreur(numero, code, "fournisseurPrincipal", (trouves.isEmpty()
                    ? "Aucun fournisseur actif ne porte ce nom : "
                    : "Plusieurs fournisseurs portent ce nom : ") + l.getFournisseurPrincipal()));
            return;
        }
        l.setFournisseurPrincipalId(trouves.get(0).getId());
        l.setFournisseurPrincipal(trouves.get(0).getRaisonSociale());
    }

    private void valider(ProduitBulkRequest.LigneImport l, Set<String> codesVus,
                         List<ProduitBulkResponse.BulkError> errors) {
        Integer numero = l.getNumeroLigne();
        if (l.getCode() == null || l.getCode().isBlank()) {
            errors.add(erreur(numero, null, "code", "Code obligatoire"));
            return;
        }
        String code = l.getCode().trim();
        if (!codesVus.add(code.toLowerCase())) {
            errors.add(erreur(numero, code, "code", "Code dupliqué dans le fichier : " + code));
        }
        if (repository.existsByCode(code)) {
            errors.add(erreur(numero, code, "code", "Code déjà utilisé : " + code));
        }
        if (l.getLibelle() == null || l.getLibelle().isBlank()) {
            errors.add(erreur(numero, code, "libelle", "Libellé obligatoire"));
        }
        resoudreFournisseur(l, numero, code, errors);
        if (l.getFamille() == null || l.getFamille().isBlank()) {
            errors.add(erreur(numero, code, "famille", "Famille obligatoire"));
        } else if (!listesChoix.estValable(LISTE_FAMILLES, l.getFamille().trim(), listesChoix.aujourdhui())) {
            errors.add(erreur(numero, code, "famille", "Famille inconnue ou clôturée : " + l.getFamille()));
        }
        if (l.getNature() == NatureArticle.DURABLE && (l.getDureeVieMois() == null || l.getDureeVieMois() <= 0)) {
            errors.add(erreur(numero, code, "dureeVieMois", "Durée de vie obligatoire pour un article durable"));
        }
        if (l.getUnite() == null) {
            errors.add(erreur(numero, code, "unite", "Unité obligatoire"));
        }
        if (l.getSeuilAlerte() == null) {
            errors.add(erreur(numero, code, "seuilAlerte", "Seuil d'alerte obligatoire"));
        }
        if (l.getPrixUnitaire() == null) {
            errors.add(erreur(numero, code, "prixUnitaire", "Prix unitaire obligatoire"));
        }
    }

    private String resoudreCategorie(String libelle, Map<String, String> cache) {
        if (libelle == null || libelle.isBlank()) {
            return null;
        }
        String cible = libelle.trim();
        String cacheKey = cible.toLowerCase();
        if (cache.containsKey(cacheKey)) {
            return cache.get(cacheKey);
        }
        CategorieStock existante = categorieRepository.findAll().stream()
                .filter(c -> cible.equalsIgnoreCase(c.getLibelle()))
                .findFirst()
                .orElse(null);
        if (existante != null) {
            cache.put(cacheKey, existante.getId());
            return existante.getId();
        }
        LocalDateTime now = LocalDateTime.now();
        CategorieStock creee = categorieRepository.save(CategorieStock.builder()
                .libelle(cible)
                .parentId(null)
                .niveau(0)
                .createdAt(now)
                .updatedAt(now)
                .build());
        cache.put(cacheKey, creee.getId());
        return creee.getId();
    }

    private ProduitBulkResponse echec(int total, List<ProduitBulkResponse.BulkError> errors) {
        return ProduitBulkResponse.builder()
                .total(total)
                .inserted(0)
                .failed(total)
                .insertedIds(List.of())
                .errors(errors)
                .build();
    }

    private ProduitBulkResponse.BulkError erreur(Integer numero, String code, String field, String message) {
        return ProduitBulkResponse.BulkError.builder()
                .numeroLigne(numero)
                .lineNumber(numero)
                .code(code)
                .field(field)
                .message(message)
                .build();
    }

    // ---------------------------------------------------------------- helpers

    /**
     * Article et ses fichiers en une transaction (lot 1 / 1i) : les contenus sont déjà dans GridFS
     * (déposés hors transaction), la transaction pose leurs métadonnées et l'article.
     */
    private ProduitStock enregistrerAvecFichiers(ProduitStock entity, FichierService.ChangementPlace photo,
                                                 FichierService.ChangementPlace fiche) {
        Long version = entity.getVersion();
        String anciennePhoto = entity.getPhotoFichierId();
        String ancienneFiche = entity.getFicheTechniqueFichierId();
        FichierService.ContenuPrepare reprisePhoto = photo == null || photo.aucun() ? null
                : fichiers.preparerReprise(entity.getPhoto(), entity.getPhotoNom(), entity.getPhotoMimeType(),
                TypeProprietaireFichier.ARTICLE, entity.getId(), photo);
        FichierService.ContenuPrepare repriseFiche = fiche == null || fiche.aucun() ? null
                : fichiers.preparerReprise(entity.getFicheTechnique(), entity.getFicheTechniqueNom(),
                entity.getFicheTechniqueMimeType(), TypeProprietaireFichier.ARTICLE, entity.getId(), fiche);
        return executeur.executer(() -> {
            entity.setVersion(version);
            FichierService.PlaceAppliquee p = fichiers.appliquer(photo, anciennePhoto, TypeProprietaireFichier.ARTICLE,
                    entity.getId(), CategorieFichier.PHOTO, "photo", "Photo retirée depuis la fiche de l'article");
            if (p.change()) {
                entity.setPhotoFichierId(p.fichierId());
                if (fichiers.reprendreEtVider(entity.getPhoto(), reprisePhoto, p, anciennePhoto, TypeProprietaireFichier.ARTICLE,
                        entity.getId(), CategorieFichier.PHOTO, "photo", "Photo retirée depuis la fiche de l'article")) {
                    entity.setPhoto(null);
                }
                entity.setPhotoNom(p.nomOriginal());
                entity.setPhotoMimeType(p.mimeType());
            }
            FichierService.PlaceAppliquee f = fichiers.appliquer(fiche, ancienneFiche, TypeProprietaireFichier.ARTICLE,
                    entity.getId(), CategorieFichier.FICHE_TECHNIQUE, "ficheTechnique",
                    "Fiche technique retirée depuis la fiche de l'article");
            if (f.change()) {
                entity.setFicheTechniqueFichierId(f.fichierId());
                if (fichiers.reprendreEtVider(entity.getFicheTechnique(), repriseFiche, f, ancienneFiche,
                        TypeProprietaireFichier.ARTICLE, entity.getId(), CategorieFichier.FICHE_TECHNIQUE, "ficheTechnique",
                        "Fiche technique retirée depuis la fiche de l'article")) {
                    entity.setFicheTechnique(null);
                }
                entity.setFicheTechniqueNom(f.nomOriginal());
                entity.setFicheTechniqueMimeType(f.mimeType());
            }
            return repository.save(entity);
        });
    }

    private Map<String, Double> totalsParProduit(Collection<String> produitIds) {
        if (produitIds.isEmpty()) {
            return Map.of();
        }
        return stockParSiteRepository.findByProduitIdIn(produitIds).stream()
                .collect(Collectors.groupingBy(StockParSite::getProduitId,
                        Collectors.summingDouble(StockParSite::getQuantite)));
    }

    private Map<String, String> libellesCategories(Collection<ProduitStock> produits) {
        Set<String> ids = produits.stream()
                .map(ProduitStock::getCategorieId)
                .filter(c -> c != null && !c.isBlank())
                .collect(Collectors.toSet());
        Map<String, String> map = new HashMap<>();
        if (ids.isEmpty()) {
            return map;
        }
        categorieRepository.findAllById(ids).forEach(c -> map.put(c.getId(), c.getLibelle()));
        return map;
    }

    private ProduitDto toDto(ProduitStock entity, double quantiteTotale, Map<String, String> categories,
                             Map<String, String> familles) {
        ProduitDto dto = mapper.toDto(entity);
        dto.setQuantiteTotale(quantiteTotale);
        dto.setCategorieLibelle(categories.get(entity.getCategorieId()));
        dto.setFamilleLibelle(familles.get(entity.getFamille()));
        return dto;
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }
}
