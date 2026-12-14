package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Contrôleur des contrôles Terrain (1d-2, catégorie C), ChangeUnit 0036, transactionnelle et rejouable.
 * Avant 1d-2, {@code controleurEmployeId} recevait l'id du <b>compte</b> connecté. Pour chaque contrôle :
 * <ul>
 *   <li>l'id désigne une fiche du Personnel : rien ;</li>
 *   <li>il désigne un compte : {@code saisiParCompteId} = cet id, puis {@code controleurEmployeId} =
 *       l'{@code employeId} du compte s'il désigne une fiche, sinon vide ({@code COMPTE_SANS_FICHE}) ;</li>
 *   <li>il ne désigne rien : rapporté ({@code REFERENCE_MORTE}), laissé tel quel.</li>
 * </ul>
 * {@code controleurNom} n'est pas touché (instantané historique). Rapport écrit s'il y a quelque chose
 * à rapporter.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ControlesTerrainControleurMigration {

    public static final String ID = "0036-controles-terrain-controleur";
    static final String CONTROLES = "terrain_controles";
    static final String COMPTES = "comptes";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        Query q = new Query(Criteria.where("controleurEmployeId").exists(true).ne(null).ne(""));
        q.fields().include("_id").include("controleurEmployeId");
        List<Document> controles = mongoTemplate.find(q, Document.class, CONTROLES);
        if (controles.isEmpty()) {
            return;
        }
        Set<String> fiches = ReferencesFiches.fiches(mongoTemplate);
        Map<String, String> employeIdParCompte = new HashMap<>();
        Query qc = new Query();
        qc.fields().include("_id").include("employeId");
        mongoTemplate.find(qc, Document.class, COMPTES)
                .forEach(d -> employeIdParCompte.put(String.valueOf(d.get("_id")), d.getString("employeId")));

        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Document d : controles) {
            Object id = d.get("_id");
            String ref = String.valueOf(d.get("controleurEmployeId"));
            if (fiches.contains(ref)) {
                continue;
            }
            if (!employeIdParCompte.containsKey(ref)) {
                c.compter("referencesMortes");
                c.rejeter(new RapportMigration.Rejet(CONTROLES, String.valueOf(id), ReferencesPiecesMigration.REFERENCE_MORTE,
                        List.of(ref)));
                continue;
            }
            String employeId = employeIdParCompte.get(ref);
            Update u = new Update().set("saisiParCompteId", ref);
            if (ReferencesFiches.renseigne(employeId) && fiches.contains(employeId)) {
                u.set("controleurEmployeId", employeId);
                c.compter("compteVersFiche");
            } else {
                u.unset("controleurEmployeId");
                c.compter("compteSansFiche");
                c.rejeter(new RapportMigration.Rejet(CONTROLES, String.valueOf(id), "COMPTE_SANS_FICHE", List.of(ref)));
            }
            mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(id)), u, CONTROLES);
        }
        if (c.comptages().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }
}
