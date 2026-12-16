package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.ArticleReferenceDto;
import com.example.Pointage_Cleanic.Enum.UniteChimie;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.services.parametres.ListeChoixService;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lecture du référentiel article par les autres modules (lot 1 / 1e, D8) : un article se crée une
 * fois, au Stock ({@code /api/stock/produits}) ; la Chimie, le Terrain et les bons le lisent ici par
 * identifiant et n'en gardent que des instantanés écrits par le serveur. Aucune écriture.
 *
 * <p>Pas de périmètre : un article n'appartient à aucun site.
 */
@Service
@RequiredArgsConstructor
public class ReferentielArticleLecture {

    public static final String LISTE_FAMILLES = "stock.famillesArticles";
    /** Familles d'article admises pour une matière première de la Chimie (CDC §8.1). */
    public static final Set<String> FAMILLES_CHIMIE = Set.of("MATIERES_PREMIERES", "EMBALLAGES");
    /** Familles d'article admises pour un produit phytosanitaire du Terrain. */
    public static final Set<String> FAMILLES_PHYTO = Set.of("CONSOMMABLES");
    /** Famille d'article d'une unité du parc matériel (Q12). */
    public static final String FAMILLE_MATERIEL = "MATERIEL";
    static final int TAILLE_MAX = 200;

    private final MongoTemplate mongoTemplate;
    private final ListeChoixService listes;

    /**
     * Unité de l'article en unité de la Chimie, {@code null} si elle n'en a pas d'équivalent. Règle
     * partagée par la fiche matière première et le « Cas à trancher » du catalogue.
     */
    public static UniteChimie uniteChimie(ProduitStock article) {
        if (article == null || article.getUnite() == null) {
            return null;
        }
        try {
            return UniteChimie.valueOf(article.getUnite().name());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Recherche côté serveur (le catalogue dépasse 200 articles).
     *
     * @param familles {@code null} ou vide = toutes ; sinon codes de {@code stock.famillesArticles}
     * @param actif    {@code null} = tous ; vrai par défaut côté route (sélecteurs)
     */
    public PageResponse<ArticleReferenceDto> rechercher(String q, List<String> familles, Boolean actif, int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAILLE_MAX),
                Sort.by("libelle").ascending()));
        if (q != null && !q.isBlank()) {
            String motif = ".*" + Pattern.quote(q.strip()) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("code").regex(motif, "i"),
                    Criteria.where("libelle").regex(motif, "i")));
        }
        if (familles != null && !familles.isEmpty()) {
            query.addCriteria(Criteria.where("famille").in(familles));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        query.fields().exclude("photo", "ficheTechnique");
        Map<String, String> libelles = listes.libelles(LISTE_FAMILLES);
        List<ArticleReferenceDto> contenu = mongoTemplate.find(query, ProduitStock.class).stream()
                .map(a -> ArticleReferenceDto.de(a, libelles.get(a.getFamille()))).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), ProduitStock.class);
        return new PageResponse<>(contenu, total);
    }

    /** Article par identifiant, sinon 404. */
    public ArticleReferenceDto parId(String id) {
        ProduitStock a = trouver(id);
        if (a == null) {
            throw new ResourceNotFoundException("Article introuvable : " + id);
        }
        return ArticleReferenceDto.de(a, listes.libelles(LISTE_FAMILLES).get(a.getFamille()));
    }

    /** Article lu par le serveur (validation d'un {@code articleId} reçu) ; 400 si absent. */
    public ProduitStock charger(String articleId) {
        if (articleId == null || articleId.isBlank()) {
            throw new IllegalArgumentException("articleId obligatoire");
        }
        ProduitStock a = trouver(articleId);
        if (a == null) {
            throw new IllegalArgumentException("Article introuvable : " + articleId);
        }
        return a;
    }

    /** Articles en une requête (listes : noms résolus en lot), par identifiant. */
    public Map<String, ProduitStock> articles(Collection<String> ids) {
        List<String> uniques = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (uniques.isEmpty()) {
            return Map.of();
        }
        Query query = new Query(Criteria.where("_id").in(uniques));
        query.fields().exclude("photo", "ficheTechnique");
        return mongoTemplate.find(query, ProduitStock.class).stream()
                .collect(Collectors.toMap(ProduitStock::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    private ProduitStock trouver(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        Query query = new Query(Criteria.where("_id").is(id));
        query.fields().exclude("photo", "ficheTechnique");
        return mongoTemplate.findOne(query, ProduitStock.class);
    }
}
