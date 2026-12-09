package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.SiteReferenceDto;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.security.FiltrePerimetre;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

/**
 * Lecture du référentiel site par les autres modules (lot 1 / 1d, D8) : recherche et fiche
 * réduite, filtrées par le périmètre du compte (D9 ; vide = tous les sites). Aucune écriture :
 * les fiches s'écrivent dans leur module propriétaire (Terrain, puis Commercial en 1f).
 */
@Service
@RequiredArgsConstructor
public class ReferentielSiteLecture {

    private final MongoTemplate mongoTemplate;
    private final FiltrePerimetre perimetre;

    /**
     * @param actif {@code null} = tous ; vrai par défaut côté route (sélecteurs)
     */
    public PageResponse<SiteReferenceDto> rechercher(String q, Boolean actif, int page, int size) {
        Query query = new Query().with(PageRequest.of(page, Math.min(Math.max(size, 1), 200), Sort.by("nom").ascending()));
        if (q != null && !q.isBlank()) {
            String motif = ".*" + Pattern.quote(q.strip()) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("code").regex(motif, "i"),
                    Criteria.where("nom").regex(motif, "i"),
                    Criteria.where("ville").regex(motif, "i")));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        perimetre.critereSites().ifPresent(query::addCriteria);
        var contenu = mongoTemplate.find(query, SiteClient.class).stream().map(SiteReferenceDto::de).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), SiteClient.class);
        return new PageResponse<>(contenu, total);
    }

    /** Site visible par le compte, sinon 404 (on ne révèle pas l'existence d'un site hors périmètre). */
    public SiteReferenceDto parId(String id) {
        SiteClient s = perimetre.siteVisible(id) ? mongoTemplate.findById(id, SiteClient.class) : null;
        if (s == null) {
            throw new ResourceNotFoundException("Site introuvable : " + id);
        }
        return SiteReferenceDto.de(s);
    }
}
