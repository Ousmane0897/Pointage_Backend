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
 * Nom du supérieur hiérarchique plus stocké (1d-2, catégorie C, {@code NomsSuperieurs}), ChangeUnit 0038,
 * transactionnelle et rejouable : {@code $unset} de {@code superieurHierarchiqueNom} sur les fiches.
 * Un {@code superieurHierarchiqueId} qui ne désigne aucune fiche ({@code REFERENCE_MORTE}) ou qui désigne
 * la fiche elle-même ({@code SUPERIEUR_SOI_MEME}) est rapporté et laissé tel quel. Les demandes de congé
 * gardent leur instantané. ⚠ {@code $unset} : retour arrière par la sauvegarde d'avant le basculement.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DossiersSuperieurNomMigration {

    public static final String ID = "0038-dossiers-superieur-nom";
    public static final String SUPERIEUR_SOI_MEME = "SUPERIEUR_SOI_MEME";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        long effaces = mongoTemplate.updateMulti(new Query(Criteria.where("superieurHierarchiqueNom").exists(true)),
                new Update().unset("superieurHierarchiqueNom"), ReferencesFiches.DOSSIERS).getModifiedCount();
        if (effaces > 0) {
            c.ajouter("nomsEffaces", (int) effaces);
        }

        Query q = new Query(Criteria.where("superieurHierarchiqueId").exists(true).ne(null).ne(""));
        q.fields().include("_id").include("superieurHierarchiqueId");
        List<Document> avecSuperieur = mongoTemplate.find(q, Document.class, ReferencesFiches.DOSSIERS);
        if (!avecSuperieur.isEmpty()) {
            Set<String> fiches = ReferencesFiches.fiches(mongoTemplate);
            for (Document d : avecSuperieur) {
                String id = String.valueOf(d.get("_id"));
                String sup = d.getString("superieurHierarchiqueId");
                if (id.equals(sup)) {
                    c.compter("superieurSoiMeme");
                    c.rejeter(new RapportMigration.Rejet(ReferencesFiches.DOSSIERS, id, SUPERIEUR_SOI_MEME, List.of(sup)));
                } else if (!fiches.contains(sup)) {
                    c.compter("referencesMortes");
                    c.rejeter(new RapportMigration.Rejet(ReferencesFiches.DOSSIERS, id,
                            ReferencesPiecesMigration.REFERENCE_MORTE, List.of(sup)));
                }
            }
        }
        if (c.comptages().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }
}
