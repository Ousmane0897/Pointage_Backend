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

import java.util.List;
import java.util.Set;

/**
 * Identité des comptes reliés lue dans la fiche (1d-2, catégorie C, {@code IdentiteComptes}),
 * ChangeUnit 0037, transactionnelle et rejouable. Sur les comptes INTERNE et AGENT :
 * <ul>
 *   <li>{@code aRelier} : comptés, laissés tels quels (l'écran ou la 0034 les relie) ;</li>
 *   <li>{@code employeId} qui désigne une fiche : {@code $unset} de prénom, nom et poste ;</li>
 *   <li>{@code employeId} sans fiche : rapporté ({@code REFERENCE_MORTE}), champs gardés.</li>
 * </ul>
 * ⚠ {@code $unset} : pas de retour arrière par script, il passe par la sauvegarde d'avant le basculement.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ComptesIdentiteFicheMigration {

    public static final String ID = "0037-comptes-identite-fiche";
    static final String COMPTES = "comptes";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        Query q = new Query(Criteria.where("type").in("INTERNE", "AGENT"));
        q.fields().include("_id").include("employeId").include("aRelier").include("prenom").include("nom").include("poste");
        List<Document> comptes = mongoTemplate.find(q, Document.class, COMPTES);
        if (comptes.isEmpty()) {
            return;
        }
        Set<String> fiches = ReferencesFiches.fiches(mongoTemplate);
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Document d : comptes) {
            if (Boolean.TRUE.equals(d.getBoolean("aRelier"))) {
                c.compter("aRelierLaisses");
                continue;
            }
            String employeId = d.getString("employeId");
            if (!ReferencesFiches.renseigne(employeId)) {
                continue;
            }
            if (!fiches.contains(employeId)) {
                c.compter("referencesMortes");
                c.rejeter(new RapportMigration.Rejet(COMPTES, String.valueOf(d.get("_id")),
                        ReferencesPiecesMigration.REFERENCE_MORTE, List.of(employeId)));
                continue;
            }
            if (!d.containsKey("prenom") && !d.containsKey("nom") && !d.containsKey("poste")) {
                continue;
            }
            mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(d.get("_id"))),
                    new Update().unset("prenom").unset("nom").unset("poste"), COMPTES);
            c.compter("identiteEffacee");
        }
        if (!c.comptages().containsKey("identiteEffacee") && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }
}
