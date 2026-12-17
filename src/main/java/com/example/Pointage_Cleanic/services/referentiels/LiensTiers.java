package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.Enum.stockv2.StatutBon;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Fiches actives des autres modules qui désignent un client ou un fournisseur (lot 1 / 1f). Lecture
 * seule ; sert à refuser la désactivation d'un tiers encore utilisé (409 {@code TIERS_UTILISE}). Le
 * message dit ce qui bloque.
 */
@Component
@RequiredArgsConstructor
public class LiensTiers {

    private final MongoTemplate mongoTemplate;

    /** Liens actifs d'un client : sites actifs (Terrain). */
    public List<String> liensClient(String clientId) {
        List<String> liens = new ArrayList<>();
        long sites = mongoTemplate.count(new Query(Criteria.where("clientId").is(clientId).and("actif").is(true)),
                SiteClient.class);
        if (sites > 0) {
            liens.add(sites + " site(s) actif(s) du Terrain");
        }
        long contrats = mongoTemplate.count(new Query(Criteria.where("clientId").is(clientId)
                .and("statut").is(StatutContrat.EN_COURS)), ContratClient.class);
        if (contrats > 0) {
            liens.add(contrats + " contrat(s) en cours");
        }
        return liens;
    }

    /**
     * Liens actifs d'un fournisseur : articles actifs dont il est le fournisseur principal, bons
     * d'entrée encore en brouillon ou soumis (Stock).
     */
    public List<String> liensFournisseur(String fournisseurId) {
        List<String> liens = new ArrayList<>();
        long articles = mongoTemplate.count(new Query(Criteria.where("fournisseurPrincipalId").is(fournisseurId)
                .and("actif").is(true)), ProduitStock.class);
        if (articles > 0) {
            liens.add(articles + " article(s) actif(s) dont il est le fournisseur principal");
        }
        long bons = mongoTemplate.count(new Query(Criteria.where("fournisseurId").is(fournisseurId)
                .and("statut").in(StatutBon.BROUILLON, StatutBon.SOUMIS)), BonEntree.class);
        if (bons > 0) {
            liens.add(bons + " bon(s) d'entrée en brouillon ou soumis");
        }
        return liens;
    }
}
