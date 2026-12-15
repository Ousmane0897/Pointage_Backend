package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.Enum.terrain.StatutMateriel;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Fiches actives des autres modules qui désignent un article (lot 1 / 1e) : matière première
 * (Chimie), produit phyto et unité de matériel (Terrain). Lecture seule ; sert à refuser la
 * désactivation d'un article encore utilisé (409 {@code ARTICLE_UTILISE}, règle du 14/12).
 *
 * <p>Chaque extension est ajoutée avec son {@code articleId} (B4 à B6) ; le message dit laquelle bloque.
 */
@Component
@RequiredArgsConstructor
public class LiensArticle {

    private final MongoTemplate mongoTemplate;

    /** Descriptions lisibles des liens actifs (vide si l'article peut être désactivé). */
    public List<String> liensActifs(String articleId) {
        List<String> liens = new ArrayList<>();
        Query actifs = new Query(Criteria.where("articleId").is(articleId).and("actif").is(true));
        if (mongoTemplate.exists(actifs, MatierePremiere.class)) {
            liens.add("une matière première active de la Chimie");
        }
        if (mongoTemplate.exists(Query.of(actifs), ProduitPhytosanitaire.class)) {
            liens.add("un produit phytosanitaire actif du Terrain");
        }
        long unites = mongoTemplate.count(new Query(Criteria.where("articleId").is(articleId)
                .and("statut").ne(StatutMateriel.REFORME)), Materiel.class);
        if (unites > 0) {
            liens.add(unites + " unité(s) de matériel dans le parc du Terrain (non réformées)");
        }
        return liens;
    }
}
