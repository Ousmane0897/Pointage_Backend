package com.example.Pointage_Cleanic.migrations.rapprochement;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * Écrit les cas non tranchés dans {@code rapprochements} (lot 1 / 1d). Rejouable : un cas déjà
 * {@code A_TRAITER} est mis à jour (motif, candidats), un cas {@code TRAITE} n'est pas rouvert.
 * Appelé dans la transaction de la migration.
 */
@Component
@RequiredArgsConstructor
public class RapprochementsEnAttente {

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    /** Vrai si le cas a été écrit ou mis à jour, faux s'il était déjà tranché. */
    public boolean signaler(NatureRapprochement nature, String migrationId, String collectionObjet,
                            String objetId, String motif, List<String> candidatsIds) {
        Query cle = cle(nature, collectionObjet, objetId);
        Rapprochement existant = mongoTemplate.findOne(cle, Rapprochement.class);
        if (existant != null && existant.getStatut() == StatutRapprochement.TRAITE) {
            return false;
        }
        List<String> candidats = candidatsIds == null ? new ArrayList<>() : new ArrayList<>(candidatsIds);
        if (existant != null) {
            mongoTemplate.updateFirst(cle, new Update()
                    .set("motif", motif)
                    .set("candidatsIds", candidats)
                    .set("migrationId", migrationId)
                    .set("majLe", clock.instant()), Rapprochement.class);
            return true;
        }
        mongoTemplate.insert(Rapprochement.builder()
                .nature(nature)
                .collectionObjet(collectionObjet)
                .objetId(objetId)
                .migrationId(migrationId)
                .motif(motif)
                .candidatsIds(candidats)
                .statut(StatutRapprochement.A_TRAITER)
                .creeLe(clock.instant())
                .majLe(clock.instant())
                .build());
        return true;
    }

    /** Décision déjà prise pour ce cas (écran), ou {@code null}. */
    public Rapprochement.Decision decision(NatureRapprochement nature, String collectionObjet, String objetId) {
        Rapprochement r = mongoTemplate.findOne(cle(nature, collectionObjet, objetId), Rapprochement.class);
        return r != null && r.getStatut() == StatutRapprochement.TRAITE ? r.getDecision() : null;
    }

    /** Le cas n'a plus lieu d'être (résolu par la règle sûre ou par le fichier de décisions). */
    public void clore(NatureRapprochement nature, String collectionObjet, String objetId,
                      Rapprochement.Decision decision) {
        mongoTemplate.updateFirst(
                cle(nature, collectionObjet, objetId).addCriteria(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)),
                new Update().set("statut", StatutRapprochement.TRAITE).set("decision", decision)
                        .set("majLe", clock.instant()).inc("version", 1),
                Rapprochement.class);
    }

    /**
     * Ferme le cas s'il est encore {@code A_TRAITER} et le renvoie tel qu'il était avant (identifiant,
     * motif, version), ou {@code null} s'il n'y avait rien à fermer.
     */
    public Rapprochement cloreSiOuvert(NatureRapprochement nature, String collectionObjet, String objetId, String motif,
                                       Rapprochement.Decision decision) {
        return mongoTemplate.findAndModify(
                cle(nature, collectionObjet, objetId).addCriteria(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)
                        .and("motif").is(motif)),
                new Update().set("statut", StatutRapprochement.TRAITE).set("decision", decision)
                        .set("majLe", clock.instant()).inc("version", 1),
                Rapprochement.class);
    }

    private static Query cle(NatureRapprochement nature, String collectionObjet, String objetId) {
        return new Query(Criteria.where("nature").is(nature).and("collectionObjet").is(collectionObjet)
                .and("objetId").is(objetId));
    }
}
