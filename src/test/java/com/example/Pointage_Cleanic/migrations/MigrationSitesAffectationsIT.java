package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration 0030 (lot 1 / 1d, conception §3.2) sur un jeu construit : libellés univoques par code
 * et par nom (casse, accents, espaces), ambigu, inconnu, historique seulement, décision du fichier
 * ({@code LIER}, {@code IGNORER}), puis 0 affectation en cours sans {@code siteId}, effectif par
 * site identique avant (par libellé) et après (par id), rejeu sans effet.
 *
 * <p>Rapport produit sur le jeu : {@code build/rapports-1d/migration-0030.txt}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationSitesAffectationsIT extends MongoTestContainer {

    private static final String DOSSIERS = "dossiers_employes";

    @Autowired
    private SitesAffectationsMigration migration;
    @Autowired
    private MongoTemplate mongoTemplate;

    private String plateau;
    private String sacreCoeur;
    private String yoffA;
    private String yoffB;
    private String almadies;

    @BeforeEach
    void preparer() {
        mongoTemplate.getCollection(DOSSIERS).drop();
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^M30-")), SiteClient.class);
        // Homonymes laissés par d'autres tests (même conteneur) : ils fausseraient l'ambiguïté.
        com.example.Pointage_Cleanic.config.SitesDeTest.retirer(mongoTemplate,
                "Agence Plateau", "Sacré-Cœur 3", "Yoff", "Almadies", "Ouakam", "Ancien Site", "Dépôt Cleanic", "Almadies Ngor");
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(SitesAffectationsMigration.ID)), RapportMigration.COLLECTION);

        plateau = site("M30-PLT", "Agence Plateau");
        sacreCoeur = site("M30-SC", "Sacré-Cœur 3");
        yoffA = site("M30-YA", "Yoff");
        yoffB = site("M30-YB", "YOFF");
        almadies = site("M30-ALM", "Almadies");

        Date hier = date(LocalDate.now(ZoneId.of("Africa/Dakar")).minusDays(1));
        dossier("d1", aff("m30-plt", null), aff("Sacre Coeur 3", null));          // par code ; par nom sans accent
        dossier("d2", aff("  agence   PLATEAU ", null));                           // par nom, espaces et casse
        dossier("d3", aff("Yoff", null));                                          // ambigu
        dossier("d4", aff("Ouakam", null), aff("Ancien Site", hier));              // inconnu ; historique seulement
        dossier("d5", aff("Dépôt Cleanic", null));                                 // décision IGNORER
        dossier("d6", aff("Almadies Ngor", null));                                 // décision LIER
        dossier("d7", aff("Ouakam", null));                                        // même libellé inconnu
        mongoTemplate.getCollection(DOSSIERS).insertOne(new Document("_id", "d8").append("matricule", "M30-8")
                .append("affectations", List.of(new Document("site", "Autre").append("siteId", almadies))));
    }

    private String site(String code, String nom) {
        return mongoTemplate.save(SiteClient.builder().code(code).nom(nom).actif(true).build()).getId();
    }

    private static Date date(LocalDate d) {
        return Date.from(d.atStartOfDay(ZoneId.of("Africa/Dakar")).toInstant());
    }

    private static Document aff(String site, Date sortie) {
        Document a = new Document("site", site);
        if (sortie != null) {
            a.append("dateSortie", sortie);
        }
        return a;
    }

    private void dossier(String id, Document... affectations) {
        mongoTemplate.getCollection(DOSSIERS).insertOne(new Document("_id", id).append("matricule", "M30-" + id)
                .append("affectations", List.of(affectations)));
    }

    private Map<String, DecisionsMigration.Decision> decisions() {
        LocalDate le = LocalDate.of(2026, 12, 9);
        Map<String, DecisionsMigration.Decision> d = new HashMap<>();
        d.put("depot cleanic", new DecisionsMigration.Decision("depot cleanic", Action.IGNORER, null, "rh", le));
        d.put("almadies ngor", new DecisionsMigration.Decision("almadies ngor", Action.LIER, almadies, "rh", le));
        return d;
    }

    @Test
    void rattache_les_univoques_rejette_le_reste_et_applique_les_decisions() throws Exception {
        Map<String, Long> effectifAvant = effectifParLibelleEnCours();

        migration.executer(decisions());

        assertThat(siteIds("d1")).containsExactly(plateau, sacreCoeur);
        assertThat(affectations("d1").get(1).getString("siteLibelleOrigine")).isEqualTo("Sacre Coeur 3");
        assertThat(affectations("d1").get(1).getString("site")).as("libellé affiché inchangé").isEqualTo("Sacre Coeur 3");
        assertThat(siteIds("d2")).containsExactly(plateau);
        assertThat(siteIds("d3")).containsExactly((String) null);
        assertThat(siteIds("d4")).containsExactly(null, null);
        assertThat(siteIds("d5")).containsExactly((String) null);
        assertThat(siteIds("d6")).containsExactly(almadies);
        assertThat(siteIds("d8")).containsExactly(almadies);

        Document rapport = dernierRapport();
        Map<String, Integer> parMotif = new TreeMap<>();
        rapport.get("parMotif", Document.class).forEach((k, v) -> parMotif.put(k, (Integer) v));
        assertThat(parMotif).containsEntry("SITE_AMBIGU", 1).containsEntry("SITE_INCONNU", 2);
        Document comptages = rapport.get("comptages", Document.class);
        assertThat(comptages.getInteger("rattachees")).isEqualTo(4);
        assertThat(comptages.getInteger("ignorees")).isEqualTo(1);
        assertThat(comptages.getInteger("affectationsEnCoursNonRattachees")).isEqualTo(3);
        assertThat(comptages.getInteger("libellesHistoriquesSeulement")).isEqualTo(1);

        List<Rapprochement> ouverts = mongoTemplate.find(new Query(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)),
                Rapprochement.class);
        assertThat(ouverts).extracting(Rapprochement::getObjetId).containsExactlyInAnyOrder("yoff", "ouakam");
        assertThat(ouverts).allMatch(r -> r.getNature() == NatureRapprochement.SITE_LIBELLE);
        assertThat(ouverts.stream().filter(r -> r.getObjetId().equals("yoff")).findFirst().orElseThrow().getCandidatsIds())
                .containsExactlyInAnyOrder(yoffA, yoffB);

        Path sortie = Path.of("build/rapports-1d/migration-0030.txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, "Migration 0030 sur le jeu de MigrationSitesAffectationsIT\n"
                + "comptages : " + comptages.toJson() + "\nparMotif : " + parMotif + "\n");

        // Les cas restants se tranchent par libellé ; après décision, 0 affectation en cours sans siteId.
        Map<String, DecisionsMigration.Decision> toutes = new HashMap<>(decisions());
        LocalDate le = LocalDate.of(2026, 12, 9);
        toutes.put("yoff", new DecisionsMigration.Decision("yoff", Action.LIER, yoffA, "rh", le));
        toutes.put("ouakam", new DecisionsMigration.Decision("ouakam", Action.LIER, almadies, "rh", le));
        migration.executer(toutes);
        assertThat(enCoursSansSiteIdHorsIgnorees()).isZero();
        assertThat(mongoTemplate.count(new Query(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class))
                .isZero();

        // Effectif par site : par libellé avant, par id après (les libellés « Ouakam » ont été liés à Almadies).
        Map<String, Long> effectifApres = effectifParSiteIdEnCours();
        assertThat(effectifApres.get(plateau)).isEqualTo(effectifAvant.get("m30-plt") + effectifAvant.get("  agence   PLATEAU "));
        assertThat(effectifApres.get(sacreCoeur)).isEqualTo(effectifAvant.get("Sacre Coeur 3"));
        assertThat(effectifApres.get(yoffA)).isEqualTo(effectifAvant.get("Yoff"));

        // Rejeu : rien ne bouge.
        List<Document> avantRejeu = mongoTemplate.findAll(Document.class, DOSSIERS);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(SitesAffectationsMigration.ID)), RapportMigration.COLLECTION);
        migration.executer(toutes);
        assertThat(mongoTemplate.findAll(Document.class, DOSSIERS)).isEqualTo(avantRejeu);
        assertThat(dernierRapport().get("comptages", Document.class).getInteger("rattachees")).isNull();
    }

    @Test
    void decision_prise_a_l_ecran_appliquee_au_rejeu() {
        migration.executer(Map.of());
        Rapprochement yoff = mongoTemplate.findOne(new Query(Criteria.where("objetId").is("yoff")), Rapprochement.class);
        yoff.setStatut(StatutRapprochement.TRAITE);
        yoff.setDecision(Rapprochement.Decision.builder().action("LIER").cibleId(yoffB).build());
        mongoTemplate.save(yoff);

        migration.executer(Map.of());
        assertThat(siteIds("d3")).containsExactly(yoffB);
    }

    private List<Document> affectations(String id) {
        Document d = mongoTemplate.findById(id, Document.class, DOSSIERS);
        return d.getList("affectations", Document.class);
    }

    private List<String> siteIds(String id) {
        return affectations(id).stream().map(a -> a.getString("siteId")).toList();
    }

    private Map<String, Long> effectifParLibelleEnCours() {
        Map<String, Long> n = new HashMap<>();
        for (Document d : mongoTemplate.findAll(Document.class, DOSSIERS)) {
            for (Document a : d.getList("affectations", Document.class)) {
                if (a.get("dateSortie") == null && a.getString("siteId") == null) {
                    n.merge(a.getString("site"), 1L, Long::sum);
                }
            }
        }
        return n;
    }

    private Map<String, Long> effectifParSiteIdEnCours() {
        Map<String, Long> n = new HashMap<>();
        for (Document d : mongoTemplate.findAll(Document.class, DOSSIERS)) {
            if (d.getString("_id").equals("d8")) {
                continue;
            }
            for (Document a : d.getList("affectations", Document.class)) {
                if (a.get("dateSortie") == null && a.getString("siteId") != null) {
                    n.merge(a.getString("siteId"), 1L, Long::sum);
                }
            }
        }
        return n;
    }

    private long enCoursSansSiteIdHorsIgnorees() {
        return mongoTemplate.findAll(Document.class, DOSSIERS).stream()
                .flatMap(d -> d.getList("affectations", Document.class).stream())
                .filter(a -> a.get("dateSortie") == null && a.getString("siteId") == null)
                .filter(a -> !"Dépôt Cleanic".equals(a.getString("site")))
                .count();
    }

    private Document dernierRapport() {
        return mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(SitesAffectationsMigration.ID))
                .with(Sort.by(Sort.Direction.DESC, "le")), Document.class, RapportMigration.COLLECTION);
    }
}
