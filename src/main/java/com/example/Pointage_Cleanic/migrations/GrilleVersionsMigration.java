package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Grille des salaires datée (lot 1 / 1f, §3.5), ChangeUnit 0051, transactionnelle et rejouable
 * (seules les grilles sans {@code versions} sont traitées) :
 * <ul>
 *   <li>une version n° 1 datée du {@value #DATE_REPRISE} (date passée permise en migration) porte
 *       le salaire de base, les primes et les indemnités actuels, qui quittent la racine ;</li>
 *   <li>{@code numeroIpres}, {@code numeroCss}, {@code rib} et {@code banque} non vides sont déplacés
 *       dans {@code paieOrigine} (décision par la migration 0052, rien n'est recopié ici) ;</li>
 *   <li>{@code version: 0} (verrou optimiste) sur une grille qui n'en a pas.</li>
 * </ul>
 * Les bulletins déjà calculés ne sont pas touchés (historique figé). Retour arrière : la sauvegarde.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GrilleVersionsMigration {

    public static final String ID = "0051-grille-versions";
    public static final String COLLECTION = "categories_professionnelles";
    static final String DATE_REPRISE = "2000-01-01";
    static final List<String> CHAMPS_PAIE = List.of("numeroIpres", "numeroCss", "rib", "banque");

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final Clock clock;

    public void executer() {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        Object dateEffet = mongoTemplate.getConverter().convertToMongoType(LocalDate.parse(DATE_REPRISE));
        for (Document g : mongoTemplate.getCollection(COLLECTION)
                .find(new Document("versions", new Document("$exists", false))).into(new ArrayList<>())) {
            Document version = new Document("numero", 1)
                    .append("dateEffet", dateEffet)
                    .append("salaireBase", g.get("salaireBase") instanceof Number n ? n.longValue() : null)
                    .append("primes", g.get("primes") instanceof List<?> l ? l : List.of())
                    .append("indemnites", g.get("indemnites") instanceof List<?> l ? l : List.of())
                    .append("origine", "MIGRATION")
                    .append("motif", "Reprise de la grille existante (" + ID + ")")
                    .append("saisiParNom", "migration")
                    .append("saisiLe", Date.from(clock.instant()))
                    .append("annulee", false);
            Document set = new Document("versions", List.of(version));
            Document unset = new Document("salaireBase", "").append("primes", "").append("indemnites", "");
            Document paie = new Document();
            for (String champ : CHAMPS_PAIE) {
                unset.append(champ, "");
                if (g.get(champ) instanceof String v && !v.isBlank()) {
                    paie.append(champ, v.strip());
                    c.compter(RapportMigration.Contenu.cle("paieOrigine", champ));
                }
            }
            if (!paie.isEmpty()) {
                set.append("paieOrigine", paie);
            }
            if (!g.containsKey("version")) {
                set.append("version", 0L);
            }
            mongoTemplate.getCollection(COLLECTION).updateOne(new Document("_id", g.get("_id")),
                    new Document("$set", set).append("$unset", unset));
            c.compter("grillesVersionnees");
        }
        if (c.comptages().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }
}
