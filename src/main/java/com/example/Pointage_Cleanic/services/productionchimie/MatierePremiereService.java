package com.example.Pointage_Cleanic.services.productionchimie;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import com.example.Pointage_Cleanic.Dto.productionchimie.MatierePremiereDto;
import com.example.Pointage_Cleanic.Enum.UniteChimie;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielArticleLecture;
import com.example.Pointage_Cleanic.Mapper.productionchimie.MatierePremiereMapper;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.exception.EmployeAlreadyExistsException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.productionchimie.MatierePremiereRepository;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Matières premières de la Chimie, extensions d'un article du catalogue unique (lot 1 / 1e, D8).
 * L'article se crée au Stock ; ici, on choisit l'article (famille {@link #FAMILLES}, unité chimie,
 * au plus une matière première par article) et on porte ce qui est propre à la Chimie (seuil, MA,
 * fiche de sécurité, solde). Code, nom et unité sont lus dans l'article à chaque lecture, en lot
 * ({@link #completer}). Plus de suppression (D4) : désactivation motivée et réactivation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatierePremiereService {

    /** Familles d'article admises pour une matière première (CDC §8.1). */
    public static final Set<String> FAMILLES = ReferentielArticleLecture.FAMILLES_CHIMIE;
    static final int MOTIF_MINIMUM = 10;
    static final String OBJET_AUDIT = "MATIERE_PREMIERE";

    private final MatierePremiereRepository repository;
    private final MatierePremiereMapper mapper;
    private final MongoTemplate mongoTemplate;
    private final ReferentielArticleLecture articles;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journalAudit;
    private final FichierService fichiers;

    /**
     * Liste paginée, triée par libellé de l'article. Le tri porte sur une donnée de l'article : la
     * page est découpée en mémoire après résolution en lot (quelques dizaines de matières premières).
     */
    public PageResponse<MatierePremiereDto> list(int page, int size, String q, Boolean sousSeuilCritique, Boolean actif) {
        Query query = new Query();
        if (q != null && !q.isBlank()) {
            query.addCriteria(Criteria.where("articleId").in(articlesCorrespondants(q)));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        if (Boolean.TRUE.equals(sousSeuilCritique)) {
            query.addCriteria(Criteria.where("$expr").is(
                    new org.bson.Document("$lte", List.of("$quantiteEnStock", "$seuilCritique"))
            ));
        }
        query.fields().exclude("ficheSecurite");
        List<MatierePremiere> toutes = completer(mongoTemplate.find(query, MatierePremiere.class)).stream()
                .sorted(PAR_LIBELLE).toList();
        int debut = Math.min(Math.max(page, 0) * Math.max(size, 1), toutes.size());
        int fin = Math.min(debut + Math.max(size, 1), toutes.size());
        return new PageResponse<>(toutes.subList(debut, fin).stream().map(mapper::toDto).toList(), toutes.size());
    }

    private static final Comparator<MatierePremiere> PAR_LIBELLE =
            Comparator.comparing(m -> m.getNom() == null ? "" : m.getNom().toLowerCase());

    /** Identifiants des articles dont le code ou le libellé contient {@code q}. */
    private List<String> articlesCorrespondants(String q) {
        String motif = ".*" + Pattern.quote(q.strip()) + ".*";
        Query query = new Query(new Criteria().orOperator(
                Criteria.where("code").regex(motif, "i"), Criteria.where("libelle").regex(motif, "i")));
        query.fields().include("_id");
        return mongoTemplate.find(query, ProduitStock.class).stream().map(ProduitStock::getId).toList();
    }

    public List<MatierePremiereDto> listActives() {
        return completer(repository.findByActifTrue()).stream().sorted(PAR_LIBELLE).map(mapper::toDto).toList();
    }

    public List<MatierePremiereDto> listSousSeuil() {
        Query query = new Query(Criteria.where("$expr").is(
                new org.bson.Document("$lte", List.of("$quantiteEnStock", "$seuilCritique"))
        ));
        return completer(mongoTemplate.find(query, MatierePremiere.class)).stream().map(mapper::toDto).toList();
    }

    public MatierePremiereDto getById(String id) {
        return mapper.toDto(loadOrThrow(id));
    }

    /** Matières premières par identifiant, code, nom et unité posés : deux requêtes en tout. */
    public Map<String, MatierePremiere> parIds(Collection<String> ids) {
        List<String> uniques = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (uniques.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, MatierePremiere> map = new LinkedHashMap<>();
        for (MatierePremiere mp : completer(repository.findAllById(uniques))) {
            map.put(mp.getId(), mp);
        }
        return map;
    }

    /** Pose code, nom et unité depuis les articles, lus en une requête. */
    public List<MatierePremiere> completer(List<MatierePremiere> matieres) {
        Map<String, ProduitStock> parId = articles.articles(matieres.stream().map(MatierePremiere::getArticleId).toList());
        for (MatierePremiere mp : matieres) {
            completer(mp, mp.getArticleId() == null ? null : parId.get(mp.getArticleId()));
        }
        return matieres;
    }

    private static void completer(MatierePremiere mp, ProduitStock article) {
        if (article == null) {
            // Pas encore rattachée (cas en attente de la migration 0043) : on montre l'ancienne fiche.
            mp.setCode(mp.getCodeOrigine());
            mp.setNom(mp.getNomOrigine());
            mp.setUnite(mp.getUniteOrigine());
            mp.setFournisseur(mp.getFournisseurOrigine());
            return;
        }
        mp.setCode(article.getCode());
        mp.setNom(article.getLibelle());
        mp.setUnite(uniteChimie(article));
        // 1f : le fournisseur est celui de l'article ; l'ancien texte ne s'affiche qu'à défaut.
        mp.setFournisseurId(article.getFournisseurPrincipalId());
        mp.setFournisseur(article.getFournisseurPrincipal() != null
                ? article.getFournisseurPrincipal() : mp.getFournisseurOrigine());
    }

    /** Unité de l'article en unité chimie, {@code null} si elle n'en a pas d'équivalent. */
    public static UniteChimie uniteChimie(ProduitStock article) {
        return ReferentielArticleLecture.uniteChimie(article);
    }

    public MatierePremiereDto create(MatierePremiereDto dto, MultipartFile ficheSecurite) throws IOException {
        controlerArticle(dto.getArticleId(), null);
        MatierePremiere entity = mapper.toEntity(dto);
        entity.setId(null);
        entity.setArticleId(dto.getArticleId());
        entity.setActif(true);
        if (entity.getQuantiteEnStock() == null) {
            entity.setQuantiteEnStock(0.0);
        }
        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setId(new org.bson.types.ObjectId().toHexString());
        return getById(enregistrer(entity, fichiers.changement(ficheSecurite, false, CategorieFichier.FDS), null).getId());
    }

    public MatierePremiereDto update(String id, MatierePremiereDto dto, MultipartFile ficheSecurite, boolean supprimerFicheSecurite) throws IOException {
        MatierePremiere entity = loadOrThrow(id);

        if (dto.getArticleId() != null && !dto.getArticleId().equals(entity.getArticleId())) {
            controlerArticle(dto.getArticleId(), id);
            entity.setArticleId(dto.getArticleId());
        }

        mapper.updateEntityFromDto(dto, entity);

        entity.setUpdatedAt(LocalDateTime.now());
        return getById(enregistrer(entity, fichiers.changement(ficheSecurite, supprimerFicheSecurite, CategorieFichier.FDS),
                "Fiche de sécurité retirée depuis la fiche de la matière première").getId());
    }

    /**
     * Article choisi pour une matière première : connu (400 sinon), actif, de famille matières
     * premières ou emballages, d'unité chimie (400 sinon), et sans autre matière première
     * (409, au plus une par article).
     */
    void controlerArticle(String articleId, String matiereId) {
        ProduitStock article = articles.charger(articleId);
        if (!article.isActif()) {
            throw new IllegalArgumentException("Article inactif : " + article.getCode());
        }
        if (!FAMILLES.contains(article.getFamille())) {
            throw new IllegalArgumentException("L'article " + article.getCode()
                    + " n'est pas une matière première ni un emballage (famille " + article.getFamille() + ")");
        }
        if (uniteChimie(article) == null) {
            throw new IllegalArgumentException("Unité de l'article " + article.getCode()
                    + " incompatible avec la Chimie (KG, G, L, ML ou PIECE) : " + article.getUnite());
        }
        Query autre = new Query(Criteria.where("articleId").is(articleId));
        if (matiereId != null) {
            autre.addCriteria(Criteria.where("_id").ne(matiereId));
        }
        if (mongoTemplate.exists(autre, MatierePremiere.class)) {
            throw new EmployeAlreadyExistsException("L'article " + article.getCode() + " a déjà une matière première");
        }
    }

    /**
     * Une matière première ne se supprime pas (D4) : elle se désactive, avec un motif d'au moins
     * {@value #MOTIF_MINIMUM} caractères, tracé au journal d'audit. Les formulations qui la citent
     * gardent leur référence. Sans effet sur une matière première déjà inactive.
     */
    public MatierePremiereDto desactiver(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        executeur.executer(() -> {
            MatierePremiere entity = loadOrThrow(id);
            if (!entity.isActif()) {
                return entity;
            }
            MatierePremiere avant = copie(entity);
            entity.setActif(false);
            entity.setMotifDesactivation(m);
            entity.setUpdatedAt(LocalDateTime.now());
            MatierePremiere enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET_AUDIT, id, entity.getCode(), avant, enregistre, m);
            return enregistre;
        });
        return getById(id);
    }

    /** Réactive une matière première : son article doit être actif. */
    public MatierePremiereDto reactiver(String id) {
        executeur.executer(() -> {
            MatierePremiere entity = loadOrThrow(id);
            if (entity.isActif()) {
                return entity;
            }
            ProduitStock article = articles.charger(entity.getArticleId());
            if (!article.isActif()) {
                throw new IllegalArgumentException("Article inactif : " + article.getCode() + ". Réactivez-le d'abord au Stock.");
            }
            MatierePremiere avant = copie(entity);
            entity.setActif(true);
            entity.setMotifDesactivation(null);
            entity.setUpdatedAt(LocalDateTime.now());
            MatierePremiere enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET_AUDIT, id, entity.getCode(), avant, enregistre,
                    "réactivation");
            return enregistre;
        });
        return getById(id);
    }

    private static MatierePremiere copie(MatierePremiere m) {
        return MatierePremiere.builder().id(m.getId()).articleId(m.getArticleId()).code(m.getCode()).nom(m.getNom())
                .actif(m.isActif()).motifDesactivation(m.getMotifDesactivation()).build();
    }

    /** Matière première, code, nom et unité posés depuis l'article ; 404 si absente. */
    public MatierePremiere loadOrThrow(String id) {
        MatierePremiere mp = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matière première introuvable : " + id));
        completer(List.of(mp));
        return mp;
    }

    public MatierePremiere getFicheSecurite(String id) {
        return loadOrThrow(id);
    }

    /** Fiche de sécurité (lot 1 / 1i : GridFS, ou octets d'avant la reprise 0055) ; vide sans fiche. */
    public java.util.Optional<FichierService.Contenu> contenuFicheSecurite(MatierePremiere mp) {
        return fichiers.place(mp.getFicheSecuriteFichierId(), mp.getFicheSecurite(), TypeProprietaireFichier.MATIERE_PREMIERE,
                CategorieFichier.FDS);
    }

    /**
     * Retire la fiche de sécurité avec un motif (lot 1 / 1i, D4 : remplace l'ancien DELETE) : le
     * fichier passe en {@code RETIRE}, il n'est plus servi, il n'est jamais supprimé.
     */
    public MatierePremiereDto retirerFicheSecurite(String id, String motif) {
        String m = FichierService.motifValide(motif);
        MatierePremiere entity = loadOrThrow(id);
        if (entity.getFicheSecuriteFichierId() == null && entity.getFicheSecurite() == null) {
            throw new ResourceNotFoundException("Aucune fiche de sécurité pour la MP : " + id);
        }
        entity.setUpdatedAt(LocalDateTime.now());
        return getById(enregistrer(entity, new FichierService.ChangementPlace(null, true), m).getId());
    }

    /** Matière première et fiche de sécurité en une transaction (lot 1 / 1i) ; contenu déjà dans GridFS. */
    private MatierePremiere enregistrer(MatierePremiere entity, FichierService.ChangementPlace fiche, String motifRetrait) {
        if (fiche.aucun()) {
            return repository.save(entity);
        }
        Long version = entity.getVersion();
        String ancienne = entity.getFicheSecuriteFichierId();
        FichierService.ContenuPrepare reprise = fichiers.preparerReprise(entity.getFicheSecurite(),
                entity.getFicheSecuriteNom(), entity.getFicheSecuriteMimeType(), TypeProprietaireFichier.MATIERE_PREMIERE,
                entity.getId(), fiche);
        return executeur.executer(() -> {
            entity.setVersion(version);
            FichierService.PlaceAppliquee p = fichiers.appliquer(fiche, ancienne, TypeProprietaireFichier.MATIERE_PREMIERE,
                    entity.getId(), CategorieFichier.FDS, "ficheSecurite", motifRetrait);
            entity.setFicheSecuriteFichierId(p.fichierId());
            if (fichiers.reprendreEtVider(entity.getFicheSecurite(), reprise, p, ancienne,
                    TypeProprietaireFichier.MATIERE_PREMIERE, entity.getId(), CategorieFichier.FDS, "ficheSecurite", motifRetrait)) {
                entity.setFicheSecurite(null);
            }
            entity.setFicheSecuriteNom(p.nomOriginal());
            entity.setFicheSecuriteMimeType(p.mimeType());
            entity.setFicheSecuriteTaille(p.fichierId() == null ? null : p.taille());
            return repository.save(entity);
        });
    }
}
