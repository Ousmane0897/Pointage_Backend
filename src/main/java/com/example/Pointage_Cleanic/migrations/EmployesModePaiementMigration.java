package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Mode de paiement des employés (lot 1 / 1f, Q15), ChangeUnit 0053, transactionnelle et rejouable
 * (seules les fiches qui portent encore {@code rib} ou {@code banque} sont traitées) :
 * <ul>
 *   <li>{@code rib} non vide et pas de {@code modePaiement} : {@code modePaiement = {VIREMENT, compte =
 *       rib, banque}} ;</li>
 *   <li>{@code modePaiement} déjà présent (saisi, ou posé par la 0052) : jamais remplacé, les anciennes
 *       valeurs non vides vont dans {@code ribOrigine} / {@code banqueOrigine} ;</li>
 *   <li>banque sans RIB : gardée dans {@code banqueOrigine} (pas de mode de paiement deviné) ;</li>
 *   <li>{@code rib} et {@code banque} retirés ({@code $unset} : retour arrière par la sauvegarde).</li>
 * </ul>
 * Rapport : des nombres seulement.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmployesModePaiementMigration {

    public static final String ID = "0053-employes-mode-paiement";
    public static final String COLLECTION = "dossiers_employes";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        Document filtre = new Document("$or", List.of(new Document("rib", new Document("$exists", true)),
                new Document("banque", new Document("$exists", true))));
        for (Document e : mongoTemplate.getCollection(COLLECTION).find(filtre).into(new ArrayList<>())) {
            String rib = nonVide(e.get("rib"));
            String banque = nonVide(e.get("banque"));
            Document set = new Document();
            if (e.get("modePaiement") instanceof Document) {
                if (rib != null) {
                    set.append("ribOrigine", rib);
                }
                if (banque != null) {
                    set.append("banqueOrigine", banque);
                }
                if (rib != null || banque != null) {
                    c.compter("modePaiementDejaPresent");
                }
            } else if (rib != null) {
                set.append("modePaiement", new Document("type", "VIREMENT").append("compte", rib).append("banque", banque));
                c.compter("modePaiementVirement");
            } else if (banque != null) {
                set.append("banqueOrigine", banque);
                c.compter("banqueSansRib");
            }
            Document maj = new Document("$unset", new Document("rib", "").append("banque", ""));
            if (!set.isEmpty()) {
                maj.append("$set", set);
            }
            mongoTemplate.getCollection(COLLECTION).updateOne(new Document("_id", e.get("_id")), maj);
            c.compter("fichesTraitees");
        }
        if (c.comptages().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }

    private static String nonVide(Object v) {
        return v instanceof String s && !s.isBlank() ? s.strip() : null;
    }
}
