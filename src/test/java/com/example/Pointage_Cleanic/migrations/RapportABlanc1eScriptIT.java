package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.testcontainers.containers.Container;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code ops/mongo/rapport-a-blanc-1e.js} et {@code controles-apres-1e.js} (1e, B9) : joués par
 * {@code mongosh} sur un jeu construit, le premier annonce, sans rien écrire et sans code ni libellé,
 * les comptages et motifs des migrations 0040 à 0046 jouées ensuite dans l'ordre du basculement
 * (un article créé par la 0043 est vu par la 0044) ; le second vérifie l'état d'après. Les
 * collections touchées sont vidées pour le test puis restaurées. Sorties : {@code build/rapports-1e/}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class RapportABlanc1eScriptIT extends MongoTestContainer {

    private static final Pattern LIGNE = Pattern.compile("^\\[(\\w+)] (\\w+) : (-?\\d+)$", Pattern.MULTILINE);
    private static final List<String> COLLECTIONS = List.of("articles", "stockv2_etats_stock",
            "production_chimie_matieres_premieres", "produits_phyto", "terrain_materiel", "magasins", "rapprochements");
    private static final String SECRET = "rb1e-";

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private ArticlesFamillesMigration m0040;
    @Autowired private ArticlesLegacyMigration m0041;
    @Autowired private ArchivageProduitsLegacyMigration m0042;
    @Autowired private MatieresPremieresArticlesMigration m0043;
    @Autowired private PhytoArticlesMigration m0044;
    @Autowired private MaterielArticlesMigration m0045;
    @Autowired private MagasinsDepartMigration m0046;

    private final Map<String, List<Document>> sauvegarde = new HashMap<>();

    @BeforeEach
    void vider() {
        for (String c : COLLECTIONS) {
            List<Document> docs = new ArrayList<>();
            mongoTemplate.getCollection(c).find().forEach(docs::add);
            sauvegarde.put(c, docs);
            mongoTemplate.getCollection(c).deleteMany(new Document());
        }
        mongoTemplate.dropCollection(ArticlesLegacyMigration.SOURCE);
        mongoTemplate.dropCollection(ArticlesLegacyMigration.ARCHIVE);
        retirerRapports();
    }

    @AfterEach
    void restaurer() {
        for (String c : COLLECTIONS) {
            mongoTemplate.getCollection(c).deleteMany(new Document());
            if (!sauvegarde.get(c).isEmpty()) {
                mongoTemplate.getCollection(c).insertMany(sauvegarde.get(c));
            }
        }
        mongoTemplate.dropCollection(ArticlesLegacyMigration.SOURCE);
        mongoTemplate.dropCollection(ArticlesLegacyMigration.ARCHIVE);
        retirerRapports();
    }

    private void retirerRapports() {
        mongoTemplate.remove(new Query(Criteria.where("migrationId").regex("^004[0-6]-")), RapportMigration.COLLECTION);
    }

    private void jeu() {
        ObjectId soude = new ObjectId();
        ObjectId javel = new ObjectId();
        mongoTemplate.getCollection("articles").insertMany(List.of(
                article(soude, "SOU-01", "Soude caustique", "MATIERE_PREMIERE", "KG", 100),
                article(javel, "JAV-01", "Javel 12°", "CONSOMMABLE", "L", 250),
                article(new ObjectId(), "BID-05", "Bidon 5 L vide", "CONSOMMABLE", "PIECE", 0),   // reclassement
                article(new ObjectId(), "XX-01", "Produit mystère", "AUTRE", "PIECE", 0),         // type inconnu
                article(new ObjectId(), "MONO-A", "Monobrosse", "MATERIEL", "PIECE", 0),
                article(new ObjectId(), "FON-A", "Fongicide", "CONSOMMABLE", "L", 0),
                article(new ObjectId(), "FON-B", "Fongicide", "CONSOMMABLE", "L", 0),
                article(new ObjectId(), "ACI-01", "Acide citrique", "MATIERE_PREMIERE", "KG", 0)));
        mongoTemplate.getCollection("stockv2_etats_stock").insertMany(List.of(
                new Document("produitId", soude.toHexString()).append("siteId", SECRET + "s1").append("quantite", 10.5),
                new Document("produitId", javel.toHexString()).append("siteId", null).append("quantite", 3.0),
                new Document("produitId", javel.toHexString()).append("siteId", SECRET + "s2").append("quantite", -1.0)));
        mongoTemplate.getCollection(ArticlesLegacyMigration.SOURCE).insertMany(List.of(
                new Document("codeProduit", "jav 01").append("nomProduit", "Eau de javel"),     // par code
                new Document("nomProduit", "SOUDE CAUSTIQUE"),                                  // par libellé
                new Document("codeProduit", SECRET + "x").append("nomProduit", "Inconnu total"), // orphelin
                new Document("nomProduit", "Fongicide")));                                       // ambigu
        mongoTemplate.getCollection("production_chimie_matieres_premieres").insertMany(List.of(
                mp("sou 01", "Soude", "KG", 12.5),          // lié par code
                mp("ACI-01", "Acide citrique", "L", 7.0),   // unité divergente
                mp("JAV-01", "Javel", "L", 0.0),            // article hors famille : conflit
                mp("", "Fongicide", "KG", 0.0),             // ambigu
                mp("GLY-01", "Glycérine", "L", 1.25),       // créé
                mp("GLY-01", "Glycérine bis", "KG", 0.0),   // code de l'article créé juste avant : conflit
                mp(null, null, null, 0.0)));                // créé, unité par défaut
        mongoTemplate.getCollection("produits_phyto").insertMany(List.of(
                phyto("Javel 12°", "H-1"),                  // lié par libellé
                phyto("Fongicide", "H-2"),                  // ambigu
                phyto("Glycérine", "H-3"),                  // article créé par la 0043, matière première : conflit
                phyto("Karaté Zeon", " mirah 2022/0001 "),  // créé
                phyto("Autre produit", "MIRAH-2022-0001"),  // même code que le précédent : conflit
                phyto("Roundup", null)));                   // créé, PHY- + id
        mongoTemplate.getCollection("terrain_materiel").insertMany(List.of(
                materiel("U-1", "MONOBROSSE", "Monobrosse 43"),
                materiel("U-2", "MONOBROSSE", "MONOBROSSE 43"),
                materiel("U-3", "ASPIRATEUR", "Aspirateur"),
                materiel("U-4", null, "Divers")));
    }

    private static Document article(ObjectId id, String code, String libelle, String type, String unite, long prix) {
        return new Document("_id", id).append("code", code).append("libelle", libelle).append("typeProduit", type)
                .append("unite", unite).append("prixUnitaire", prix).append("actif", true).append("version", 0L);
    }

    private static Document mp(String code, String nom, String unite, double stock) {
        Document d = new Document("quantiteEnStock", stock).append("actif", true);
        if (code != null) d.append("code", code);
        if (nom != null) d.append("nom", nom);
        if (unite != null) d.append("unite", unite);
        return d;
    }

    private static Document phyto(String nom, String homologation) {
        Document d = new Document("nomCommercial", nom).append("actif", true);
        if (homologation != null) d.append("numeroHomologation", homologation);
        return d;
    }

    private static Document materiel(String code, String type, String nom) {
        Document d = new Document("code", SECRET + code).append("nom", nom).append("statut", "EN_SERVICE");
        if (type != null) d.append("type", type);
        return d;
    }

    @Test
    void le_rapport_a_blanc_annonce_ce_que_feront_les_migrations_et_les_controles_d_apres_concordent() throws Exception {
        jeu();
        String sortie = jouer("rapport-a-blanc-1e.js");
        assertThat(sortie).as("aucun code ni libellé").doesNotContain(SECRET, "Soude", "Fongicide", "SOU-01", "Karaté");
        assertThat(mongoTemplate.getCollection("articles").countDocuments(new Document("famille", new Document("$exists", true))))
                .as("lecture seule").isZero();

        Map<String, Integer> blanc = new TreeMap<>();
        Matcher m = LIGNE.matcher(sortie);
        while (m.find()) {
            blanc.put(m.group(1) + "." + m.group(2), Integer.parseInt(m.group(3)));
        }

        m0040.executer(Map.of());
        m0041.executer(Map.of());
        m0042.executer();
        m0043.executer(Map.of());
        m0044.executer(Map.of());
        m0045.executer(Map.of());
        m0046.executer();

        assertThat(blanc.get("0039.articlesLus")).isEqualTo(8);
        verifier(blanc, "0040", List.of("famillePoseeMatieresPremieres", "famillePoseeConsommables", "famillePoseeMateriel",
                "famillePoseeProduitsFinis", "famillePoseeEpiTenues"), List.of("TYPE_INCONNU", "RECLASSEMENT_PROPOSE"));
        verifier(blanc, "0041", List.of("lus", "liesParCode", "liesParLibelle"),
                List.of("ARTICLE_LEGACY_ORPHELIN", "ARTICLE_LEGACY_AMBIGU"));
        verifier(blanc, "0043", List.of("lues", "liesParCode", "liesParLibelle", "crees", "uniteParDefaut"),
                List.of("UNITE_DIVERGENTE", "CONFLIT_CODE", "ARTICLE_AMBIGU"));
        verifier(blanc, "0044", List.of("lus", "liesParLibelle", "crees"), List.of("CONFLIT_CODE", "ARTICLE_AMBIGU"));
        verifier(blanc, "0045", List.of("groupes", "unitesSansArticle"), List.of("MATERIEL_A_REGROUPER"));
        verifier(blanc, "0046", List.of("magasinsCrees"), List.of());
        assertThat(blanc.get("0044.UNITE_A_CONFIRMER")).isEqualTo((int) mongoTemplate.getCollection("rapprochements")
                .countDocuments(new Document("motif", PhytoArticlesMigration.UNITE_A_CONFIRMER)));

        // Le jeu exerce chaque règle
        assertThat(blanc).containsEntry("0040.TYPE_INCONNU", 1).containsEntry("0040.RECLASSEMENT_PROPOSE", 1)
                .containsEntry("0041.liesParCode", 1).containsEntry("0041.liesParLibelle", 1)
                .containsEntry("0041.ARTICLE_LEGACY_ORPHELIN", 1).containsEntry("0041.ARTICLE_LEGACY_AMBIGU", 1)
                .containsEntry("0043.liesParCode", 1).containsEntry("0043.crees", 2).containsEntry("0043.uniteParDefaut", 1)
                .containsEntry("0043.UNITE_DIVERGENTE", 1).containsEntry("0043.CONFLIT_CODE", 2)
                .containsEntry("0043.ARTICLE_AMBIGU", 1).containsEntry("0043.enAttente", 4)
                .containsEntry("0044.liesParLibelle", 1).containsEntry("0044.crees", 2).containsEntry("0044.CONFLIT_CODE", 2)
                .containsEntry("0044.ARTICLE_AMBIGU", 1).containsEntry("0044.UNITE_A_CONFIRMER", 2)
                .containsEntry("0045.groupes", 3).containsEntry("0045.unitesSansArticle", 4)
                .containsEntry("0046.magasinsCrees", 2)
                .containsEntry("avant.valeurStock", 1550).containsEntry("avant.soldeChimieMilliemes", 20750);

        // Contrôles après migration : les « attendu 0 » valent 0, les autres égalent le rapport à blanc
        String controles = jouer("controles-apres-1e.js");
        assertThat(controles).doesNotContain(SECRET, "Soude", "Fongicide");
        Matcher z = Pattern.compile("^(\\w+) \\(attendu 0\\) : (\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nZero = 0;
        while (z.find()) {
            assertThat(z.group(2)).as(z.group(1)).isEqualTo("0");
            nZero++;
        }
        assertThat(nZero).isEqualTo(5);
        Matcher e = Pattern.compile("^(\\w+) \\[(\\w+) (\\w+)] : (-?\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nEgaux = 0;
        while (e.find()) {
            assertThat(Integer.parseInt(e.group(4))).as(e.group(1)).isEqualTo(blanc.get(e.group(2) + "." + e.group(3)));
            nEgaux++;
        }
        assertThat(nEgaux).isEqualTo(11);
    }

    private String jouer(String script) throws Exception {
        MongoTestContainer.conteneur().copyFileToContainer(
                MountableFile.forHostPath("ops/mongo/" + script), "/tmp/" + script);
        String uri = "mongodb://localhost:27017/" + mongoTemplate.getDb().getName() + "?directConnection=true";
        Container.ExecResult r = MongoTestContainer.conteneur().execInContainer("mongosh", uri, "--quiet", "--file", "/tmp/" + script);
        assertThat(r.getExitCode()).as(r.getStderr()).isZero();
        Files.createDirectories(Path.of("build/rapports-1e"));
        Files.writeString(Path.of("build/rapports-1e/" + script.replace(".js", ".txt")), r.getStdout());
        return r.getStdout();
    }

    private void verifier(Map<String, Integer> blanc, String migration, List<String> comptages, List<String> motifs) {
        List<Document> r = mongoTemplate.find(new Query(Criteria.where("migrationId").regex("^" + migration + "-")),
                Document.class, RapportMigration.COLLECTION);
        assertThat(r).as("rapport " + migration).hasSize(1);
        Document c = r.get(0).get("comptages", Document.class);
        Document parMotif = r.get(0).get("parMotif", Document.class);
        List<String> ecarts = new ArrayList<>();
        for (String k : comptages) {
            int attendu = c == null || c.get(k) == null ? 0 : ((Number) c.get(k)).intValue();
            if (!Integer.valueOf(attendu).equals(blanc.getOrDefault(migration + "." + k, -1))) {
                ecarts.add(k + " : migration " + attendu + ", rapport à blanc " + blanc.get(migration + "." + k));
            }
        }
        for (String k : motifs) {
            int attendu = parMotif == null || parMotif.get(k) == null ? 0 : ((Number) parMotif.get(k)).intValue();
            if (!Integer.valueOf(attendu).equals(blanc.getOrDefault(migration + "." + k, -1))) {
                ecarts.add(k + " : migration " + attendu + ", rapport à blanc " + blanc.get(migration + "." + k));
            }
        }
        assertThat(ecarts).as("écarts " + migration).isEmpty();
    }
}
