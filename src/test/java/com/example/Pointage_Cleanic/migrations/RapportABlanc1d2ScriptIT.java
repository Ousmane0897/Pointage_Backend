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
 * {@code ops/mongo/rapport-a-blanc-1d2.js} et {@code controles-apres-1d2.js} (1d-2, B8) : joués par
 * {@code mongosh} sur un jeu construit, le premier annonce, sans rien écrire et sans donnée personnelle,
 * les comptages et motifs des migrations 0035 à 0038 jouées ensuite ; le second vérifie l'état d'après.
 * Les collections touchées sont vidées pour le test puis restaurées. Sorties : {@code build/rapports-1d2/}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class RapportABlanc1d2ScriptIT extends MongoTestContainer {

    private static final Pattern LIGNE = Pattern.compile("^\\[(\\d{4})] (\\w+) : (\\d+)$", Pattern.MULTILINE);
    private static final List<String> COLLECTIONS = List.of("dossiers_employes", "comptes", "terrain_controles",
            "sanctions", "evaluations_periodiques", "production_chimie_controles_qualite",
            "terrain_maintenances_programmees");

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private ReferencesPiecesMigration m0035;
    @Autowired private ControlesTerrainControleurMigration m0036;
    @Autowired private ComptesIdentiteFicheMigration m0037;
    @Autowired private DossiersSuperieurNomMigration m0038;

    private final Map<String, List<Document>> sauvegarde = new HashMap<>();
    private final ObjectId compteObjectId = new ObjectId();

    @BeforeEach
    void vider() {
        for (String c : COLLECTIONS) {
            List<Document> docs = new ArrayList<>();
            mongoTemplate.getCollection(c).find().forEach(docs::add);
            sauvegarde.put(c, docs);
            mongoTemplate.getCollection(c).deleteMany(new Document());
        }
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
        retirerRapports();
    }

    private void retirerRapports() {
        mongoTemplate.remove(new Query(Criteria.where("migrationId").regex("^003[5-8]-")), RapportMigration.COLLECTION);
    }

    private void jeu() {
        mongoTemplate.getCollection("dossiers_employes").insertMany(List.of(
                fiche("rb-f1", "Diop", "Awa").append("superieurHierarchiqueId", "rb-mort").append("superieurHierarchiqueNom", "Chef Disparu"),
                fiche("rb-f2", "Sy", "Binta").append("superieurHierarchiqueId", "rb-f1").append("superieurHierarchiqueNom", "Awa Diop"),
                fiche("rb-f3", "Ba", "Ali").append("superieurHierarchiqueId", "rb-f3")));
        mongoTemplate.getCollection("comptes").insertMany(List.of(
                compte(compteObjectId, "INTERNE", "rb-f1", false),          // ObjectId : comme en production
                compte("rb-k2", "AGENT", "rb-f2", false),
                compte("rb-k3", "INTERNE", "rb-disparue", false),
                compte("rb-k4", "INTERNE", null, true),
                compte("rb-k5", "INTERNE", null, false),
                compte("rb-k6", "EXTERNE", "rb-f3", false)));
        mongoTemplate.getCollection("terrain_controles").insertMany(List.of(
                new Document("_id", "rb-t1").append("controleurEmployeId", "rb-f2"),
                new Document("_id", "rb-t2").append("controleurEmployeId", compteObjectId.toHexString()),
                new Document("_id", "rb-t3").append("controleurEmployeId", "rb-k5"),
                new Document("_id", "rb-t4").append("controleurEmployeId", "rb-inconnu")));
        mongoTemplate.getCollection("sanctions").insertMany(List.of(
                new Document("_id", "rb-s1").append("employeId", "rb-f1"),
                new Document("_id", "rb-s2").append("employeId", "rb-mort-s")));
        mongoTemplate.getCollection("evaluations_periodiques").insertOne(
                new Document("_id", "rb-e1").append("employeId", "rb-f2").append("evaluateurId", "rb-mort-e"));
        mongoTemplate.getCollection("production_chimie_controles_qualite").insertOne(
                new Document("_id", "rb-c1").append("controleurId", "rb-f3"));
        mongoTemplate.getCollection("terrain_maintenances_programmees").insertOne(
                new Document("_id", "rb-p1").append("technicienEmployeId", ""));
    }

    private static Document fiche(String id, String nom, String prenom) {
        return new Document("_id", id).append("matricule", "RB-" + id).append("nom", nom).append("prenom", prenom)
                .append("email", id + "@exemple.test").append("statut", "ACTIF").append("version", 0L);
    }

    private static Document compte(Object id, String type, String employeId, boolean aRelier) {
        Document d = new Document("_id", id).append("type", type).append("actif", true).append("aRelier", aRelier)
                .append("identifiants", new Document("email", "c" + id + "@exemple.test"))
                .append("prenom", "Awa").append("nom", "Diop").append("poste", "Chef");
        if (employeId != null) d.append("employeId", employeId);
        return d;
    }

    @Test
    void le_rapport_a_blanc_annonce_ce_que_feront_les_migrations_et_les_controles_d_apres_sont_a_zero() throws Exception {
        jeu();
        long nomsAvant = mongoTemplate.getCollection("dossiers_employes")
                .countDocuments(new Document("superieurHierarchiqueNom", new Document("$exists", true)));
        String sortie = jouer("rapport-a-blanc-1d2.js");
        assertThat(sortie).as("aucune donnée personnelle").doesNotContain("exemple.test", "Diop", "Awa", "rb-");
        assertThat(mongoTemplate.getCollection("dossiers_employes")
                .countDocuments(new Document("superieurHierarchiqueNom", new Document("$exists", true))))
                .as("lecture seule").isEqualTo(nomsAvant);

        Map<String, Integer> blanc = new TreeMap<>();
        Matcher m = LIGNE.matcher(sortie);
        while (m.find()) {
            blanc.put(m.group(1) + "." + m.group(2), Integer.parseInt(m.group(3)));
        }

        m0035.executer();
        m0036.executer();
        m0037.executer();
        m0038.executer();

        Document r35 = rapport(ReferencesPiecesMigration.ID);
        int controlees = r35.get("comptages", Document.class).entrySet().stream()
                .filter(e -> e.getKey().startsWith("controlees")).mapToInt(e -> ((Number) e.getValue()).intValue()).sum();
        assertThat(blanc.get("0035.referencesControlees")).isEqualTo(controlees);
        verifier(blanc, "0035", r35, List.of(), List.of("REFERENCE_MORTE"));
        verifier(blanc, "0036", rapport(ControlesTerrainControleurMigration.ID),
                List.of("compteVersFiche", "compteSansFiche", "referencesMortes"), List.of("COMPTE_SANS_FICHE", "REFERENCE_MORTE"));
        verifier(blanc, "0037", rapport(ComptesIdentiteFicheMigration.ID),
                List.of("identiteEffacee", "aRelierLaisses", "referencesMortes"), List.of("REFERENCE_MORTE"));
        verifier(blanc, "0038", rapport(DossiersSuperieurNomMigration.ID),
                List.of("nomsEffaces", "referencesMortes", "superieurSoiMeme"), List.of("REFERENCE_MORTE", "SUPERIEUR_SOI_MEME"));

        // Le jeu exerce chaque règle
        assertThat(blanc).containsEntry("0035.REFERENCE_MORTE", 2).containsEntry("0036.compteVersFiche", 1)
                .containsEntry("0036.COMPTE_SANS_FICHE", 1).containsEntry("0036.REFERENCE_MORTE", 1)
                .containsEntry("0037.identiteEffacee", 2).containsEntry("0037.aRelierLaisses", 1)
                .containsEntry("0037.REFERENCE_MORTE", 1).containsEntry("0038.nomsEffaces", 2)
                .containsEntry("0038.SUPERIEUR_SOI_MEME", 1).containsEntry("0038.REFERENCE_MORTE", 1);

        // Contrôles après migration : les « attendu 0 » valent 0, les autres égalent le rapport à blanc
        String controles = jouer("controles-apres-1d2.js");
        assertThat(controles).doesNotContain("exemple.test", "Diop", "rb-");
        Matcher z = Pattern.compile("^(\\w+) \\(attendu 0\\) : (\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nZero = 0;
        while (z.find()) {
            assertThat(z.group(2)).as(z.group(1)).isEqualTo("0");
            nZero++;
        }
        assertThat(nZero).isEqualTo(3);
        Matcher e = Pattern.compile("^(\\w+) \\[(\\d{4}) (\\w+)] : (\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nEgaux = 0;
        while (e.find()) {
            assertThat(Integer.parseInt(e.group(4))).as(e.group(1)).isEqualTo(blanc.get(e.group(2) + "." + e.group(3)));
            nEgaux++;
        }
        assertThat(nEgaux).isEqualTo(4);
    }

    private String jouer(String script) throws Exception {
        MongoTestContainer.conteneur().copyFileToContainer(
                MountableFile.forHostPath("ops/mongo/" + script), "/tmp/" + script);
        String uri = "mongodb://localhost:27017/" + mongoTemplate.getDb().getName() + "?directConnection=true";
        Container.ExecResult r = MongoTestContainer.conteneur().execInContainer("mongosh", uri, "--quiet", "--file", "/tmp/" + script);
        assertThat(r.getExitCode()).as(r.getStderr()).isZero();
        Files.createDirectories(Path.of("build/rapports-1d2"));
        Files.writeString(Path.of("build/rapports-1d2/" + script.replace(".js", ".txt")), r.getStdout());
        return r.getStdout();
    }

    private void verifier(Map<String, Integer> blanc, String migration, Document rapport, List<String> comptages, List<String> motifs) {
        Document c = rapport.get("comptages", Document.class);
        Document parMotif = rapport.get("parMotif", Document.class);
        List<String> ecarts = new ArrayList<>();
        for (String k : comptages) {
            int attendu = c.get(k) == null ? 0 : ((Number) c.get(k)).intValue();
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

    private Document rapport(String id) {
        List<Document> r = mongoTemplate.find(new Query(Criteria.where("migrationId").is(id)), Document.class,
                RapportMigration.COLLECTION);
        assertThat(r).as("rapport " + id).hasSize(1);
        return r.get(0);
    }
}
