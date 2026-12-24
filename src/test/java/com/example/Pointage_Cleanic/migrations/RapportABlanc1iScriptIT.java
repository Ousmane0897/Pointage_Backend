package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import org.bson.Document;
import org.bson.types.Binary;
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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code ops/mongo/rapport-a-blanc-1i.js} et {@code controles-apres-1i.js} (1i, B8) : joués par
 * {@code mongosh} sur un jeu construit qui touche les 13 emplacements, le premier annonce, sans rien
 * écrire et sans nom de fichier ni identifiant, les comptages de la migration 0055 jouée ensuite
 * (fichiers, volume, lots bornés à 50 Mo, motifs), plus l'estimation de durée, l'espace disque et la
 * taille des sauvegardes ; le second vérifie l'état d'après (empreintes recalculées sur GridFS et sur
 * les anciens octets, aucun orphelin) et voit une altération. Les collections touchées sont vidées
 * pour le test puis restaurées. Sorties : {@code build/rapports-1i/}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class RapportABlanc1iScriptIT extends MongoTestContainer {

    private static final Pattern LIGNE = Pattern.compile("^\\[(\\w+)] (\\w+) : (-?\\d+)$", Pattern.MULTILINE);
    private static final List<String> COLLECTIONS = List.of("dossiers_employes", "contrats", "documents_employes",
            "rh_absences", "sanctions", "articles", "production_chimie_matieres_premieres",
            "production_chimie_controles_qualite", "terrain_controles", "terrain_interventions", "sites_clients",
            "fichiers", "fs.files", "fs.chunks", "rapprochements");
    private static final String SECRET = "rb1i-secret-";
    private static final int MO = 1024 * 1024;

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private FichiersGridFsMigration migration;

    private final Map<String, List<Document>> sauvegarde = new HashMap<>();
    private final ObjectId dossierJpeg = new ObjectId();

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
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(FichiersGridFsMigration.ID)), RapportMigration.COLLECTION);
    }

    // ─── Contenus, reconnus par leur signature ──────────────────────────────────────────────────

    private static byte[] avec(byte[] entete, int taille, int graine) {
        byte[] o = new byte[Math.max(taille, entete.length)];
        for (int i = entete.length; i < o.length; i++) {
            o[i] = (byte) ('a' + (i * 7 + graine) % 26);
        }
        System.arraycopy(entete, 0, o, 0, entete.length);
        return o;
    }

    private static byte[] pdf(int taille, int graine) {
        return avec("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII), taille, graine);
    }

    private static byte[] jpeg(int graine) {
        return avec(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0}, 3000, graine);
    }

    private static byte[] png(int graine) {
        return avec(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R'}, 2000, graine);
    }

    private static byte[] webp() {
        return avec("RIFF\u0000\u0010\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1), 1500, 3);
    }

    private static byte[] gif() {
        return avec("GIF89a".getBytes(StandardCharsets.US_ASCII), 1200, 4);
    }

    /** Ni signature ni texte : inconnu pour Tika comme pour le script. */
    private static byte[] inconnu() {
        byte[] o = new byte[800];
        for (int i = 0; i < o.length; i++) {
            o[i] = (byte) (i % 3 == 0 ? 0 : 0x80 + i % 100);
        }
        return o;
    }

    private static Binary b(byte[] o) {
        return new Binary(o);
    }

    private void jeu() {
        mongoTemplate.getCollection("dossiers_employes").insertMany(List.of(
                new Document("_id", dossierJpeg).append("photo", b(jpeg(1))),
                new Document("photo", b(pdf(4000, 1))),                               // TYPE_NON_ADMIS
                new Document("photo", b(new byte[0])),                                // vide
                new Document("nom", SECRET + "sans-photo")));
        mongoTemplate.getCollection("contrats").insertMany(List.of(
                new Document("fichierContrat", b(pdf(50_000, 2))).append("fichierContratNom", SECRET + "contrat.pdf")
                        .append("fichierContratMimeType", "application/pdf"),
                new Document("fichierContrat", b(pdf(10 * MO + 512 * 1024, 3)))   // TROP_VOLUMINEUX, type équivalent
                        .append("fichierContratNom", SECRET + "gros.pdf").append("fichierContratMimeType", "application/x-pdf")));
        mongoTemplate.getCollection("documents_employes").insertOne(
                new Document("fichier", b(png(2))).append("fichierNom", SECRET + "cni.jpg").append("typeMime", "image/jpeg")); // TYPE_DIVERGENT
        mongoTemplate.getCollection("rh_absences").insertMany(List.of(
                new Document("pieceJustificative", new Document("data", b(pdf(9000, 4))).append("nom", SECRET + "certificat.pdf")
                        .append("mimeType", "application/pdf")),
                new Document("motif", SECRET + "sans-piece")));
        mongoTemplate.getCollection("sanctions").insertOne(new Document("piecesJointes", List.of(
                new Document("contenu", b(pdf(7000, 5))).append("nom", SECRET + "constat.pdf").append("mimeType", "application/pdf"),
                new Document("nom", SECRET + "piece-sans-contenu"),                // vide
                new Document("contenu", b(inconnu())).append("nom", SECRET + "x.bin"))));  // TYPE_INCONNU
        mongoTemplate.getCollection("articles").insertMany(List.of(
                new Document("photo", b(webp())).append("photoMimeType", "image/webp")
                        .append("ficheTechnique", b(pdf(20_000, 6))).append("ficheTechniqueNom", SECRET + "ft.pdf"),
                new Document("photo", b(gif())).append("photoMimeType", "image/gif"))); // TYPE_NON_ADMIS
        mongoTemplate.getCollection("production_chimie_matieres_premieres").insertOne(
                new Document("ficheSecurite", b(pdf(15_000, 7))).append("ficheSecuriteMimeType", "application/pdf"));
        mongoTemplate.getCollection("production_chimie_controles_qualite").insertOne(
                new Document("photos", List.of(new Document("contenu", b(jpeg(3))), new Document("contenu", b(jpeg(4))))));
        mongoTemplate.getCollection("terrain_controles").insertOne(
                new Document("photos", List.of(new Document("contenu", b(png(5))).append("mimeType", "image/png"))));
        mongoTemplate.getCollection("terrain_interventions").insertMany(List.of(
                new Document("photos", List.of(new Document("contenu", b(jpeg(6))).append("nomFichier", SECRET + "avant.jpg")))
                        .append("signatureClient", new Document("dataUrl",
                                "data:image/png;base64," + Base64.getEncoder().encodeToString(png(7)))),
                new Document("signatureClient", new Document("dataUrl", "data:image/png;base64,@@@ illisible"))));
        // Six cahiers des charges de 9 Mo : lots bornés à 50 Mo (5 puis 1)
        List<Document> sites = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sites.add(new Document("nom", SECRET + "site" + i).append("cahierDesChargesFichier", b(pdf(9 * MO, 10 + i)))
                    .append("cahierDesChargesNomFichier", SECRET + "cdc" + i + ".pdf"));
        }
        mongoTemplate.getCollection("sites_clients").insertMany(sites);
    }

    @Test
    void le_rapport_a_blanc_annonce_ce_que_fera_la_0055_et_les_controles_d_apres_concordent() throws Exception {
        jeu();
        String sortie = jouer("rapport-a-blanc-1i.js");
        assertThat(sortie).as("ni nom de fichier ni identifiant").doesNotContain(SECRET, dossierJpeg.toHexString(), "%PDF");
        assertThat(mongoTemplate.getCollection("fichiers").countDocuments()).as("lecture seule").isZero();
        assertThat(mongoTemplate.getCollection("fs.files").countDocuments()).as("lecture seule").isZero();

        Map<String, Integer> blanc = new TreeMap<>();
        Matcher m = LIGNE.matcher(sortie);
        while (m.find()) {
            blanc.put(m.group(1) + "." + m.group(2), Integer.parseInt(m.group(3)));
        }

        migration.executer(Map.of());
        verifier(blanc);

        // Le jeu exerce chaque règle
        assertThat(blanc)
                .containsEntry("0055.fichiersCopies", 23).containsEntry("0055.lots", 14)
                .containsEntry("0055.copiesSiteCahierDesCharges", 6).containsEntry("0055.lusDossierPhoto", 3)
                .containsEntry("0055.videsDossierPhoto", 1).containsEntry("0055.videsSanctionPiece", 1)
                .containsEntry("0055.illisiblesInterventionSignature", 1)
                .containsEntry("0055.motifTypeNonAdmis", 2).containsEntry("0055.motifTypeInconnu", 1)
                .containsEntry("0055.motifTypeDivergent", 1).containsEntry("0055.motifTropVolumineux", 1)
                .containsEntry("0055.echecsCopie", 0)
                .containsEntry("avant.fichiersAVerifier", 5).containsEntry("avant.tailleMaxMo", 10);
        assertThat(blanc.get("0055.moCopies")).isEqualTo(65);
        assertThat(blanc.get("estimation.dureeSecondes")).isPositive();
        assertThat(blanc.get("estimation.dureeHauteSecondes")).isEqualTo(2 * blanc.get("estimation.dureeSecondes"));
        assertThat(blanc.get("disque.espaceSupplementaireMo")).isGreaterThan(blanc.get("0055.moCopies"));
        assertThat(blanc).containsKeys("disque.espaceLibreMo", "sauvegarde.tailleActuelleEstimeeMo",
                "sauvegarde.tailleApresPhase1EstimeeMo", "estimation.lectureMoParSeconde");

        // Contrôles après migration : les « attendu 0 » valent 0, les autres égalent le rapport à blanc
        String controles = jouer("controles-apres-1i.js");
        assertThat(controles).doesNotContain(SECRET, dossierJpeg.toHexString());
        Matcher z = Pattern.compile("^(\\w+) \\(attendu 0\\) : (\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nZero = 0;
        while (z.find()) {
            assertThat(z.group(2)).as(z.group(1)).isEqualTo("0");
            nZero++;
        }
        assertThat(nZero).isEqualTo(8);
        Matcher e = Pattern.compile("^(\\w+) \\[(\\w+) (\\w+)] : (-?\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nEgaux = 0;
        while (e.find()) {
            assertThat(Integer.parseInt(e.group(4))).as(e.group(1)).isEqualTo(blanc.get(e.group(2) + "." + e.group(3)));
            nEgaux++;
        }
        assertThat(nEgaux).isEqualTo(33);
        assertThat(controles).contains("depotsSansMetadonnee [info] : 0", "collStats fs.chunks : ");

        // Les contrôles voient une altération : morceau GridFS modifié, fichierId retiré d'un élément
        Document morceau = mongoTemplate.getCollection("fs.chunks").find().first();
        byte[] donnees = ((Binary) morceau.get("data")).getData();
        byte[] altere = Arrays.copyOf(donnees, donnees.length);
        altere[altere.length - 1] ^= 1;
        mongoTemplate.getCollection("fs.chunks").updateOne(new Document("_id", morceau.get("_id")),
                new Document("$set", new Document("data", new Binary(altere))));
        mongoTemplate.getCollection("dossiers_employes").updateOne(new Document("_id", dossierJpeg),
                new Document("$unset", new Document("photoFichierId", "")));
        String apres = jouer("controles-apres-1i.js");
        assertThat(apres).contains("empreinteContenuDivergente (attendu 0) : 1", "elementsAvecOctetsSansFichierId (attendu 0) : 1");
    }

    private String jouer(String script) throws Exception {
        MongoTestContainer.conteneur().copyFileToContainer(
                MountableFile.forHostPath("ops/mongo/" + script), "/tmp/" + script);
        String uri = "mongodb://localhost:27017/" + mongoTemplate.getDb().getName() + "?directConnection=true";
        Container.ExecResult r = MongoTestContainer.conteneur().execInContainer("mongosh", uri, "--quiet", "--file", "/tmp/" + script);
        assertThat(r.getExitCode()).as(r.getStderr()).isZero();
        Files.createDirectories(Path.of("build/rapports-1i"));
        Files.writeString(Path.of("build/rapports-1i/" + script.replace(".js", ".txt")), r.getStdout());
        return r.getStdout();
    }

    /** Chaque comptage du rapport de la 0055 égale la ligne [0055] du rapport à blanc, et réciproquement. */
    private void verifier(Map<String, Integer> blanc) {
        List<Document> r = mongoTemplate.find(new Query(Criteria.where("migrationId").is(FichiersGridFsMigration.ID)),
                Document.class, RapportMigration.COLLECTION);
        assertThat(r).as("rapport 0055").hasSize(1);
        Document c = r.get(0).get("comptages", Document.class);
        List<String> ecarts = new ArrayList<>();
        for (String k : c.keySet()) {
            int attendu = ((Number) c.get(k)).intValue();
            if (!Integer.valueOf(attendu).equals(blanc.get("0055." + k))) {
                ecarts.add(k + " : migration " + attendu + ", rapport à blanc " + blanc.get("0055." + k));
            }
        }
        blanc.forEach((k, v) -> {
            if (k.startsWith("0055.") && !c.containsKey(k.substring(5)) && v != 0) {
                ecarts.add(k + " : absent du rapport de la migration, rapport à blanc " + v);
            }
        });
        assertThat(ecarts).as("écarts 0055").isEmpty();
    }
}
