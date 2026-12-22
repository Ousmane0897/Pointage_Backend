package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.FournisseurReferenceDto;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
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
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lecture du référentiel fournisseur par les autres modules (lot 1 / 1f, D8) : un fournisseur se crée
 * une fois, aux Finances ({@code /api/finances/fournisseurs}) ; le Stock (bon d'entrée, article) et
 * l'Industrie (réception de matières) le lisent ici par identifiant et n'en gardent que des
 * instantanés écrits par le serveur. Aucune écriture, pas de périmètre.
 */
@Service
@RequiredArgsConstructor
public class ReferentielFournisseurLecture {

    static final int TAILLE_MAX = 200;

    private final MongoTemplate mongoTemplate;

    /** Recherche côté serveur (code, raison sociale, NINEA), triée par raison sociale, 200 au plus. */
    public PageResponse<FournisseurReferenceDto> rechercher(String q, Boolean actif, int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAILLE_MAX),
                Sort.by("raisonSociale").ascending()));
        critereRecherche(q).ifPresent(query::addCriteria);
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        List<FournisseurReferenceDto> contenu = mongoTemplate.find(query, Fournisseur.class).stream()
                .map(FournisseurReferenceDto::de).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), Fournisseur.class);
        return new PageResponse<>(contenu, total);
    }

    /** Critère de recherche partagé avec la liste du Commercial. */
    public static java.util.Optional<Criteria> critereRecherche(String q) {
        if (q == null || q.isBlank()) {
            return java.util.Optional.empty();
        }
        String motif = ".*" + Pattern.quote(q.strip()) + ".*";
        return java.util.Optional.of(new Criteria().orOperator(
                Criteria.where("code").regex(motif, "i"),
                Criteria.where("raisonSociale").regex(motif, "i"),
                Criteria.where("ninea").regex(motif, "i")));
    }

    /** Fournisseur par identifiant, sinon 404. */
    public FournisseurReferenceDto parId(String id) {
        Fournisseur c = id == null || id.isBlank() ? null : mongoTemplate.findById(id, Fournisseur.class);
        if (c == null) {
            throw new ResourceNotFoundException("Fournisseur introuvable : " + id);
        }
        return FournisseurReferenceDto.de(c);
    }

    /** Fournisseur lu par le serveur (validation d'un {@code fournisseurId} reçu) ; 400 s'il est absent. */
    public Fournisseur charger(String fournisseurId) {
        if (fournisseurId == null || fournisseurId.isBlank()) {
            throw new IllegalArgumentException("fournisseurId obligatoire");
        }
        Fournisseur c = mongoTemplate.findById(fournisseurId, Fournisseur.class);
        if (c == null) {
            throw new IllegalArgumentException("Fournisseur introuvable : " + fournisseurId);
        }
        return c;
    }

    /** Fournisseur actif lu par le serveur (nouvelle référence) ; 400 s'il est absent ou désactivé. */
    public Fournisseur chargerActif(String fournisseurId) {
        Fournisseur c = charger(fournisseurId);
        if (!c.isActif()) {
            throw new IllegalArgumentException("Fournisseur désactivé : " + c.getCode());
        }
        return c;
    }

    /**
     * Fiches actives dont la raison sociale normalisée est celle-ci (deux au plus) : rattachement
     * d'un texte d'import à une seule fiche, sinon rien n'est deviné (règle du 17/12).
     */
    public List<Fournisseur> parRaisonSociale(String raisonSociale) {
        String normalisee = com.example.Pointage_Cleanic.services.tiers.RegleTiers.raisonSociale(raisonSociale);
        if (normalisee.isEmpty()) {
            return List.of();
        }
        return mongoTemplate.find(new Query(Criteria.where("raisonSocialeNormalisee").is(normalisee)
                .and("actif").is(true)).limit(2), Fournisseur.class);
    }

    /** Fournisseurs en une requête (listes : noms résolus en lot), par identifiant. */
    public Map<String, Fournisseur> fournisseurs(Collection<String> ids) {
        List<String> uniques = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (uniques.isEmpty()) {
            return Map.of();
        }
        return mongoTemplate.find(new Query(Criteria.where("_id").in(uniques)), Fournisseur.class).stream()
                .collect(Collectors.toMap(Fournisseur::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }
}
