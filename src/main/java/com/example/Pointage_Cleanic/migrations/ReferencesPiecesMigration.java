package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Contrôle des références vers les fiches du Personnel portées par les pièces (1d-2, catégorie B),
 * ChangeUnit 0035, <b>sans aucune écriture</b> hors rapport. Pour chaque couple (collection, champ) de
 * {@link #REFERENCES}, chaque valeur renseignée doit désigner une fiche ; sinon rejet
 * {@code REFERENCE_MORTE} (id de la pièce, id référencé). Aucun rattachement par le nom : les noms
 * libres historiques restent des instantanés. Rapport écrit seulement s'il y a une référence morte.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReferencesPiecesMigration {

    public static final String ID = "0035-references-pieces";
    public static final String REFERENCE_MORTE = "REFERENCE_MORTE";

    /** Références contrôlées : collection et champ. */
    public record Reference(String collection, String champ) {
        String cleComptage(String prefixe) {
            return RapportMigration.Contenu.cle(prefixe, collection + "_" + champ);
        }
    }

    public static final List<Reference> REFERENCES = List.of(
            new Reference("sanctions", "employeId"),
            new Reference("besoins_formation", "employeId"),
            new Reference("evaluations_periodiques", "employeId"),
            new Reference("evaluations_periodiques", "evaluateurId"),
            new Reference("production_chimie_ordres_fabrication", "operateurResponsableId"),
            new Reference("production_chimie_controles_qualite", "controleurId"),
            new Reference("terrain_evenements_materiel", "technicienEmployeId"),
            new Reference("terrain_maintenances_programmees", "technicienEmployeId"));

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;

    public void executer() {
        Set<String> fiches = ReferencesFiches.fiches(mongoTemplate);
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Reference r : REFERENCES) {
            Query q = new Query(Criteria.where(r.champ()).exists(true).ne(null).ne(""));
            q.fields().include("_id").include(r.champ());
            for (Document d : mongoTemplate.find(q, Document.class, r.collection())) {
                Object valeur = d.get(r.champ());
                String ref = valeur == null ? null : String.valueOf(valeur);
                if (!ReferencesFiches.renseigne(ref)) {
                    continue;
                }
                c.compter(r.cleComptage("controlees"));
                if (!fiches.contains(ref)) {
                    c.compter(r.cleComptage("mortes"));
                    c.rejeter(new RapportMigration.Rejet(r.collection(), String.valueOf(d.get("_id")),
                            REFERENCE_MORTE, List.of(ref)));
                }
            }
        }
        if (c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.parMotif());
    }
}
