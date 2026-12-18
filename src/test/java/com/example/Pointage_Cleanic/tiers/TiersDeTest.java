package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.services.tiers.RegleTiers;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

/**
 * Fiches client et fournisseur d'essai (lot 1 / 1f) pour les tests du Stock : depuis 1f, un bon
 * d'entrée d'achat porte un {@code fournisseurId} et un destinataire CLIENT un {@code clientId}.
 * Une fiche active par raison sociale, créée au premier appel puis réutilisée.
 */
public final class TiersDeTest {

    private TiersDeTest() {
    }

    public static String fournisseur(MongoTemplate mongo, String raisonSociale) {
        String normalisee = RegleTiers.raisonSociale(raisonSociale);
        Fournisseur f = mongo.findOne(new Query(Criteria.where("code").is("FRS-ESSAI-" + normalisee)), Fournisseur.class);
        if (f == null) {
            f = mongo.insert(Fournisseur.builder().code("FRS-ESSAI-" + normalisee).raisonSociale(raisonSociale)
                    .raisonSocialeNormalisee(normalisee).actif(true).build());
        }
        return f.getId();
    }

    public static String client(MongoTemplate mongo, String raisonSociale) {
        String normalisee = RegleTiers.raisonSociale(raisonSociale);
        Client c = mongo.findOne(new Query(Criteria.where("code").is("CLI-ESSAI-" + normalisee)), Client.class);
        if (c == null) {
            c = mongo.insert(Client.builder().code("CLI-ESSAI-" + normalisee).raisonSociale(raisonSociale)
                    .raisonSocialeNormalisee(normalisee).actif(true).build());
        }
        return c.getId();
    }
}
