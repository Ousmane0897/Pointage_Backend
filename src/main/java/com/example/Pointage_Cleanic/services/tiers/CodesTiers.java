package com.example.Pointage_Cleanic.services.tiers;

import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Codes des fiches client et fournisseur (lot 1 / 1f) : {@code CLI-0001}, {@code FRS-0001}, attribués
 * par le serveur, sans exercice (une fiche n'est pas une pièce). Compteur atomique
 * ({@code findAndModify $inc}, même modèle que {@code CompteurLotService}) dans
 * {@code compteurs_referentiels} ; 4 chiffres au moins, le compteur s'allonge au-delà de 9999.
 */
@Component
@RequiredArgsConstructor
public class CodesTiers {

    public static final String COLLECTION = "compteurs_referentiels";
    public static final String CLIENT = "CLI";
    public static final String FOURNISSEUR = "FRS";

    private final MongoTemplate mongoTemplate;

    public String suivant(String prefixe) {
        Document d = mongoTemplate.findAndModify(new Query(Criteria.where("_id").is(prefixe)),
                new Update().inc("compteur", 1L),
                FindAndModifyOptions.options().upsert(true).returnNew(true), Document.class, COLLECTION);
        long n = ((Number) d.get("compteur")).longValue();
        return prefixe + "-" + String.format("%04d", n);
    }
}
