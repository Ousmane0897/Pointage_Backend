package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiers;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiersGridFs;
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

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migration 0055 (fichiers des documents copiés dans GridFS, phase 1, lot 1 / 1i) sur des jeux
 * construits : les 13 emplacements copiés avec 0 divergence d'empreinte, octets laissés en place ;
 * base déjà migrée non écrite ; cas à vérifier (4 motifs) et décisions du fichier ; lots bornés à
 * 50 Mo avec des fichiers proches de la taille maximale, un seul contenu en mémoire ; interruption au
 * milieu d'un lot puis reprise sans doublon ; octets gardés à côté d'un fichier en place copiés en
 * {@code REMPLACE}. Rapport sans nom de fichier.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class FichiersGridFsMigrationIT extends MongoTestContainer {

    private static final String PREFIXE = "MGFS-";
    private static final int MO = 1024 * 1024;

    @Autowired private FichiersGridFsMigration migration;
    @Autowired private StockageFichiers stockage;
    @Autowired private MongoTemplate mongoTemplate;

    private final List<String[]> crees = new ArrayList<>();

    @BeforeEach
    void absorberLesRestes() {
        // Éléments laissés par d'autres classes de test : repris ici, pour que chaque test ne voie que les siens.
        migration.observer(null);
        migration.executer(Map.of());
    }

    @AfterEach
    void nettoyer() {
        migration.observer(null);
        List<String> ids = crees.stream().map(c -> c[1]).toList();
        for (String[] c : crees) {
            mongoTemplate.getCollection(c[0]).deleteOne(new Document("_id", new ObjectId(c[1])));
        }
        List<String> fichiers = mongoTemplate.find(new Query(Criteria.where("proprietaire.id").in(ids)), Fichier.class)
                .stream().map(Fichier::getId).toList();
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.FICHIER_A_VERIFIER)
                .and("objetId").in(fichiers)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("proprietaire.id").in(ids)), Fichier.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(FichiersGridFsMigration.ID)), RapportMigration.COLLECTION);
        crees.clear();
    }

    // ─── Jeux ────────────────────────────────────────────────────────────────────────────────────

    private ObjectId inserer(String collection, Document doc) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(collection).insertOne(doc.append("_id", id));
        crees.add(new String[]{collection, id.toHexString()});
        return id;
    }

    static byte[] pdf(int taille) {
        byte[] entete = "%PDF-1.4\n%essai\n".getBytes(StandardCharsets.US_ASCII);
        byte[] fin = "\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        byte[] b = new byte[Math.max(taille, entete.length + fin.length)];
        new Random(taille).nextBytes(b);
        System.arraycopy(entete, 0, b, 0, entete.length);
        System.arraycopy(fin, 0, b, b.length - fin.length, fin.length);
        return b;
    }

    static byte[] png(int graine) {
        byte[] b = Arrays.copyOf(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                0, 0, 0, 0x0D, 'I', 'H', 'D', 'R'}, 200);
        Random r = new Random(graine);
        for (int i = 16; i < b.length; i++) {
            b[i] = (byte) r.nextInt(256);
        }
        return b;
    }

    /** Un élément de chaque emplacement : collection, document, chemin de {@code fichierId}, octets. */
    private record Cas(FichiersGridFsMigration.Emplacement emplacement, ObjectId id, String cheminFichierId,
                       String nomEmplacement, byte[] octets, String nom) {
    }

    private FichiersGridFsMigration.Emplacement emplacement(String code) {
        return FichiersGridFsMigration.EMPLACEMENTS.stream().filter(e -> e.code().equals(code)).findFirst().orElseThrow();
    }

    private List<Cas> treizeEmplacements() {
        List<Cas> l = new ArrayList<>();
        byte[] pdf = pdf(5000);
        ObjectId dossier = inserer("dossiers_employes", new Document("matricule", PREFIXE + "D1").append("photo", new Binary(png(1))));
        l.add(new Cas(emplacement("DOSSIER_PHOTO"), dossier, "photoFichierId", "photo", png(1), "photo"));
        ObjectId contrat = inserer("contrats", new Document("employeId", dossier.toHexString()).append("fichierContrat", new Binary(pdf))
                .append("fichierContratNom", "contrat-confidentiel-dupont.pdf").append("fichierContratMimeType", "application/pdf"));
        l.add(new Cas(emplacement("CONTRAT_FICHIER"), contrat, "fichierContratFichierId", "fichierContrat", pdf,
                "contrat-confidentiel-dupont.pdf"));
        ObjectId document = inserer("documents_employes", new Document("employeId", dossier.toHexString())
                .append("fichier", new Binary(pdf(5001))).append("fichierNom", "cni-dupont.pdf").append("typeMime", "application/pdf")
                .append("dateUpload", java.util.Date.from(java.time.Instant.parse("2025-03-01T10:00:00Z"))));
        l.add(new Cas(emplacement("DOCUMENT_RH"), document, "fichierId", "fichier", pdf(5001), "cni-dupont.pdf"));
        ObjectId absence = inserer("rh_absences", new Document("employeId", dossier.toHexString()).append("pieceJustificative",
                new Document("id", "pj").append("nom", "certificat-medical.pdf").append("mimeType", "application/pdf")
                        .append("data", new Binary(pdf(5002)))));
        l.add(new Cas(emplacement("ABSENCE_JUSTIFICATIF"), absence, "pieceJustificative.fichierId", "pieceJustificative",
                pdf(5002), "certificat-medical.pdf"));
        ObjectId sanction = inserer("sanctions", new Document("employeId", dossier.toHexString()).append("piecesJointes", List.of(
                new Document("nom", "rapport.pdf").append("mimeType", "application/pdf").append("contenu", new Binary(pdf(5003))),
                new Document("nom", "photo.png").append("mimeType", "image/png").append("contenu", new Binary(png(2))))));
        l.add(new Cas(emplacement("SANCTION_PIECE"), sanction, "piecesJointes.0.fichierId", "piecesJointes.0", pdf(5003), "rapport.pdf"));
        l.add(new Cas(emplacement("SANCTION_PIECE"), sanction, "piecesJointes.1.fichierId", "piecesJointes.1", png(2), "photo.png"));
        ObjectId article = inserer("articles", new Document("code", PREFIXE + "A1")
                .append("photo", new Binary(png(3))).append("photoNom", "a.png").append("photoMimeType", "image/png")
                .append("ficheTechnique", new Binary(pdf(5004))).append("ficheTechniqueNom", "ft.pdf")
                .append("ficheTechniqueMimeType", "application/pdf"));
        l.add(new Cas(emplacement("ARTICLE_PHOTO"), article, "photoFichierId", "photo", png(3), "a.png"));
        l.add(new Cas(emplacement("ARTICLE_FICHE_TECHNIQUE"), article, "ficheTechniqueFichierId", "ficheTechnique", pdf(5004), "ft.pdf"));
        ObjectId mp = inserer("production_chimie_matieres_premieres", new Document("code", PREFIXE + "MP")
                .append("ficheSecurite", new Binary(pdf(5005))).append("ficheSecuriteNom", "fds.pdf")
                .append("ficheSecuriteMimeType", "application/pdf"));
        l.add(new Cas(emplacement("MATIERE_PREMIERE_FDS"), mp, "ficheSecuriteFichierId", "ficheSecurite", pdf(5005), "fds.pdf"));
        ObjectId cqc = inserer("production_chimie_controles_qualite", new Document("lotId", PREFIXE + "L").append("photos", List.of(
                new Document("nomFichier", "c.png").append("mimeType", "image/png").append("contenu", new Binary(png(4))))));
        l.add(new Cas(emplacement("CONTROLE_CHIMIE_PHOTO"), cqc, "photos.0.fichierId", "photos.0", png(4), "c.png"));
        ObjectId cqt = inserer("terrain_controles", new Document("siteId", PREFIXE + "S").append("photos", List.of(
                new Document("nomFichier", "sans-octets.png"),
                new Document("nomFichier", "t.png").append("mimeType", "image/png").append("contenu", new Binary(png(5))))));
        l.add(new Cas(emplacement("CONTROLE_TERRAIN_PHOTO"), cqt, "photos.1.fichierId", "photos.1", png(5), "t.png"));
        String signature = "data:image/png;base64," + Base64.getEncoder().encodeToString(png(7));
        ObjectId intervention = inserer("terrain_interventions", new Document("siteId", PREFIXE + "S").append("photos", List.of(
                new Document("nomFichier", "i.png").append("mimeType", "image/png").append("contenu", new Binary(png(6)))))
                .append("signatureClient", new Document("nom", "Client").append("dataUrl", signature)));
        l.add(new Cas(emplacement("INTERVENTION_PHOTO"), intervention, "photos.0.fichierId", "photos.0", png(6), "i.png"));
        l.add(new Cas(emplacement("INTERVENTION_SIGNATURE"), intervention, "signatureClient.fichierId", "signatureClient",
                png(7), "signature"));
        ObjectId site = inserer("sites_clients", new Document("code", PREFIXE + "S1").append("cahierDesChargesFichier", new Binary(pdf(5006)))
                .append("cahierDesChargesNomFichier", "cahier.pdf").append("cahierDesChargesMimeType", "application/pdf"));
        l.add(new Cas(emplacement("SITE_CAHIER_DES_CHARGES"), site, "cahierDesChargesFichierId", "cahierDesChargesFichier",
                pdf(5006), "cahier.pdf"));
        return l;
    }

    // ─── Lectures ────────────────────────────────────────────────────────────────────────────────

    private Document brut(String collection, ObjectId id) {
        return mongoTemplate.getCollection(collection).find(new Document("_id", id)).first();
    }

    private static Object a(Document d, String chemin) {
        Object v = d;
        for (String p : chemin.split("\\.")) {
            v = v instanceof Document doc ? doc.get(p) : v instanceof List<?> l ? l.get(Integer.parseInt(p)) : null;
        }
        return v;
    }

    private byte[] contenu(Fichier f) throws Exception {
        try (InputStream in = stockage.lire(f.getStockageRef())) {
            return in.readAllBytes();
        }
    }

    private List<Fichier> fichiersDe(ObjectId proprietaire) {
        return mongoTemplate.find(new Query(Criteria.where("proprietaire.id").is(proprietaire.toHexString())), Fichier.class);
    }

    private long rapports() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .countDocuments(new Document("migrationId", FichiersGridFsMigration.ID));
    }

    private Document dernierRapport() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", FichiersGridFsMigration.ID)).sort(new Document("le", -1)).first();
    }

    private Rapprochement cas(String fichierId) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.FICHIER_A_VERIFIER)
                .and("objetId").is(fichierId)), Rapprochement.class);
    }

    // ─── Tests ───────────────────────────────────────────────────────────────────────────────────

    @Test
    void les_13_emplacements_sont_copies_sans_divergence_les_octets_restent_et_le_rejeu_n_ecrit_rien() throws Exception {
        List<Cas> jeu = treizeEmplacements();
        assertThat(jeu.stream().map(c -> c.emplacement().code()).distinct()).hasSize(13);

        migration.executer(Map.of());

        for (Cas c : jeu) {
            String code = c.emplacement().code() + " " + c.nomEmplacement();
            Document d = brut(c.emplacement().collection(), c.id());
            Object fichierId = a(d, c.cheminFichierId());
            assertThat(fichierId).as(code + " : fichierId posé").isInstanceOf(String.class);
            Fichier f = mongoTemplate.findById((String) fichierId, Fichier.class);
            assertThat(f).as(code).isNotNull();
            assertThat(f.getStatut()).isEqualTo(StatutFichier.ACTIF);
            assertThat(f.getOrigine()).isEqualTo(FichiersGridFsMigration.ID);
            assertThat(f.getProprietaire().getType()).as(code).isEqualTo(c.emplacement().type());
            assertThat(f.getProprietaire().getId()).isEqualTo(c.id().toHexString());
            assertThat(f.getCategorie()).as(code).isEqualTo(c.emplacement().categorie());
            assertThat(f.getEmplacement()).as(code).isEqualTo(c.nomEmplacement());
            assertThat(f.getNomOriginal()).as(code).isEqualTo(c.nom());
            assertThat(f.getTaille()).isEqualTo(c.octets().length);
            assertThat(f.getSha256()).as(code + " : empreinte").isEqualTo(StockageFichiersGridFs.sha256Hex(c.octets()));
            assertThat(contenu(f)).as(code + " : 0 divergence").isEqualTo(c.octets());
            assertThat(cas(f.getId())).as(code + " : aucun doute").isNull();
            // Phase 1 : les octets restent dans le document.
            String prefixe = c.cheminFichierId().substring(0, c.cheminFichierId().lastIndexOf('.') + 1);
            Object octets = a(d, prefixe + c.emplacement().champOctets());
            assertThat(octets).as(code + " : octets conservés").isNotNull();
        }
        Document doc = mongoTemplate.getCollection("documents_employes").find(new Document("_id", jeu.get(2).id())).first();
        Fichier document = mongoTemplate.findById(doc.getString("fichierId"), Fichier.class);
        assertThat(document.getCreeLe()).as("date du document repris").isEqualTo(java.time.Instant.parse("2025-03-01T10:00:00Z"));
        Document terrain = brut("terrain_controles", jeu.stream()
                .filter(c -> c.emplacement().code().equals("CONTROLE_TERRAIN_PHOTO")).findFirst().orElseThrow().id());
        assertThat(a(terrain, "photos.0.fichierId")).as("élément sans octets : rien").isNull();

        Document r = dernierRapport();
        Document comptages = r.get("comptages", Document.class);
        assertThat(comptages.getInteger("copiesSanctionPiece")).isGreaterThanOrEqualTo(2);
        assertThat(comptages.getInteger("copiesInterventionSignature")).isGreaterThanOrEqualTo(1);
        assertThat(r.toJson()).as("rapport sans nom de fichier ni contenu")
                .doesNotContain("dupont").doesNotContain("certificat").doesNotContain("cahier.pdf").doesNotContain("base64");
        assertThat(comptages.keySet()).allSatisfy(k -> assertThat(k).doesNotContain(".").doesNotStartWith("$"));

        // Rejeu : base déjà migrée, aucune écriture.
        List<Document> avant = new ArrayList<>();
        for (Cas c : jeu) {
            avant.add(brut(c.emplacement().collection(), c.id()));
        }
        long fichiers = mongoTemplate.count(new Query(), Fichier.class);
        long depots = mongoTemplate.getCollection("fs.files").countDocuments();
        long nbRapports = rapports();
        migration.executer(Map.of());
        for (int i = 0; i < jeu.size(); i++) {
            assertThat(brut(jeu.get(i).emplacement().collection(), jeu.get(i).id())).isEqualTo(avant.get(i));
        }
        assertThat(mongoTemplate.count(new Query(), Fichier.class)).isEqualTo(fichiers);
        assertThat(mongoTemplate.getCollection("fs.files").countDocuments()).isEqualTo(depots);
        assertThat(rapports()).as("aucun rapport : rien n'a été écrit").isEqualTo(nbRapports);
    }

    @Test
    void contenus_douteux_copies_et_signales_puis_tranches_par_le_fichier_de_decisions() throws Exception {
        byte[] inconnu = new byte[300];
        new Random(42).nextBytes(inconnu);
        inconnu[0] = 0x13;
        ObjectId aInconnu = inserer("articles", new Document("code", PREFIXE + "INC")
                .append("photo", new Binary(inconnu)).append("photoMimeType", "image/png"));
        ObjectId mpNonAdmis = inserer("production_chimie_matieres_premieres", new Document("code", PREFIXE + "NA")
                .append("ficheSecurite", new Binary(png(9))).append("ficheSecuriteMimeType", "application/pdf"));
        ObjectId aDivergent = inserer("articles", new Document("code", PREFIXE + "DIV")
                .append("photo", new Binary(png(10))).append("photoMimeType", "image/jpg"));
        ObjectId aEquivalent = inserer("articles", new Document("code", PREFIXE + "EQ")
                .append("photo", new Binary(png(11))).append("photoMimeType", "image/x-png"));
        byte[] gros = pdf(10 * MO + 512 * 1024);
        ObjectId aGros = inserer("articles", new Document("code", PREFIXE + "GROS")
                .append("ficheTechnique", new Binary(gros)).append("ficheTechniqueMimeType", "application/pdf"));

        migration.executer(Map.of());

        Fichier fInconnu = fichiersDe(aInconnu).get(0);
        Fichier fNonAdmis = fichiersDe(mpNonAdmis).get(0);
        Fichier fDivergent = fichiersDe(aDivergent).get(0);
        Fichier fGros = fichiersDe(aGros).get(0);
        assertThat(List.of(fInconnu, fNonAdmis, fDivergent, fGros)).as("toujours copiés et servis")
                .allSatisfy(f -> assertThat(f.getStatut()).isEqualTo(StatutFichier.ACTIF));
        assertThat(contenu(fGros)).isEqualTo(gros);
        assertThat(cas(fInconnu.getId()).getMotif()).isEqualTo(FichiersGridFsMigration.TYPE_INCONNU);
        assertThat(cas(fNonAdmis.getId()).getMotif()).as("PNG en FDS : non admis (et divergent)")
                .isEqualTo(FichiersGridFsMigration.TYPE_NON_ADMIS);
        assertThat(cas(fDivergent.getId()).getMotif()).isEqualTo(FichiersGridFsMigration.TYPE_DIVERGENT);
        assertThat(cas(fGros.getId()).getMotif()).isEqualTo(FichiersGridFsMigration.TROP_VOLUMINEUX);
        assertThat(cas(fichiersDe(aEquivalent).get(0).getId())).as("image/x-png = image/png").isNull();
        assertThat(cas(fGros.getId()).getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);
        Document comptages = dernierRapport().get("comptages", Document.class);
        assertThat(comptages.getInteger("motifTypeDivergent")).as("non admis et divergent comptés tous deux").isGreaterThanOrEqualTo(2);

        String csv = """
                idSource;action;idCible;auteur;date
                ARTICLE:%s:photo;RETIRER;;direction;2026-12-20
                %s;CONSERVER;;direction;2026-12-20
                %s;RETIRER;;direction;2026-12-20
                ARTICLE:%s:photo;RETIRER;;direction;2026-12-20
                """.formatted(aInconnu.toHexString(), fDivergent.getId(), fGros.getId(), new ObjectId().toHexString());
        Map<String, DecisionsMigration.DecisionLibre> decisions = DecisionsMigration.lireActions(FichiersGridFsMigration.ID,
                FichiersGridFsMigration.ACTIONS, new BufferedReader(new StringReader(csv)));
        migration.executer(decisions);

        assertThat(mongoTemplate.findById(fInconnu.getId(), Fichier.class).getStatut()).isEqualTo(StatutFichier.RETIRE);
        assertThat(mongoTemplate.findById(fInconnu.getId(), Fichier.class).getMotifRetrait()).contains("Fichier de décisions");
        assertThat(cas(fInconnu.getId()).getStatut()).isEqualTo(StatutRapprochement.TRAITE);
        assertThat(brut("articles", aInconnu).get("photo")).as("octets jamais retirés en phase 1").isNotNull();
        assertThat(mongoTemplate.findById(fDivergent.getId(), Fichier.class).getStatut()).isEqualTo(StatutFichier.ACTIF);
        assertThat(cas(fDivergent.getId()).getDecision().getAction()).isEqualTo(FichiersGridFsMigration.CONSERVER);
        assertThat(mongoTemplate.findById(fGros.getId(), Fichier.class).getStatut())
                .as("RETIRER refusé pour un fichier seulement trop volumineux").isEqualTo(StatutFichier.ACTIF);
        assertThat(cas(fGros.getId()).getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);
        Document r = dernierRapport();
        assertThat(r.get("parMotif", Document.class).getInteger(FichiersGridFsMigration.DECISION_INVALIDE)).isEqualTo(1);
        assertThat(r.get("parMotif", Document.class).getInteger("DECISION_FICHIER_INCONNU")).isEqualTo(1);
        assertThat(cas(fNonAdmis.getId()).getStatut()).as("sans décision, le cas reste").isEqualTo(StatutRapprochement.A_TRAITER);
    }

    @Test
    void lots_bornes_a_50_mo_avec_des_fichiers_proches_de_la_taille_maximale_un_seul_contenu_en_memoire() throws Exception {
        int presqueMax = 10 * MO - 512 * 1024; // 9,5 Mo, sous la taille maximale de 10 Mo
        List<ObjectId> articles = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            articles.add(inserer("articles", new Document("code", PREFIXE + "BIG" + i)
                    .append("ficheTechnique", new Binary(pdf(presqueMax + i))).append("ficheTechniqueMimeType", "application/pdf")));
        }
        List<long[]> lots = new ArrayList<>();
        AtomicInteger tenusMax = new AtomicInteger();
        migration.observer(new FichiersGridFsMigration.Observateur() {
            @Override
            public void octetsLus(int enMemoire, long taille) {
                tenusMax.accumulateAndGet(enMemoire, Math::max);
            }

            @Override
            public void lotEcrit(int nombre, long octets) {
                lots.add(new long[]{nombre, octets});
            }
        });

        migration.executer(Map.of());

        assertThat(lots).as("6 fichiers de 9,5 Mo : 5 puis 1").extracting(l -> l[0]).containsExactly(5L, 1L);
        assertThat(lots).allSatisfy(l -> assertThat(l[1]).isLessThanOrEqualTo(50L * MO));
        assertThat(tenusMax.get()).as("un seul contenu tenu en mémoire à la fois").isEqualTo(1);
        for (int i = 0; i < 6; i++) {
            List<Fichier> f = fichiersDe(articles.get(i));
            assertThat(f).hasSize(1);
            assertThat(f.get(0).getSha256()).isEqualTo(StockageFichiersGridFs.sha256Hex(pdf(presqueMax + i)));
            assertThat(cas(f.get(0).getId())).as("sous la taille maximale").isNull();
        }
    }

    @Test
    void interrompue_au_milieu_d_un_lot_elle_reprend_sans_doublon() {
        List<ObjectId> articles = new ArrayList<>();
        for (int i = 0; i < 250; i++) {
            articles.add(inserer("articles", new Document("code", PREFIXE + "N" + i).append("photo", new Binary(png(1000 + i)))
                    .append("photoMimeType", "image/png")));
        }
        long depotsAvant = mongoTemplate.getCollection("fs.files").countDocuments();
        migration.observer(new FichiersGridFsMigration.Observateur() {
            @Override
            public void depose(int rang) {
                if (rang == 150) {
                    throw new IllegalStateException("arrêt simulé du conteneur");
                }
            }
        });
        assertThatThrownBy(() -> migration.executer(Map.of())).hasMessageContaining("arrêt simulé");

        long repris = articles.stream().filter(a -> brut("articles", a).get("photoFichierId") != null).count();
        assertThat(repris).as("premier lot de 100 écrit, lot interrompu non écrit").isEqualTo(100);
        assertThat(mongoTemplate.count(new Query(Criteria.where("proprietaire.id")
                .in(articles.stream().map(ObjectId::toHexString).toList())), Fichier.class)).isEqualTo(100);
        assertThat(mongoTemplate.getCollection("fs.files").countDocuments() - depotsAvant)
                .as("100 dépôts écrits + 50 du lot interrompu, sans métadonnée (orphelins du job hebdomadaire)").isEqualTo(150);

        migration.observer(null);
        migration.executer(Map.of());

        for (int i = 0; i < articles.size(); i++) {
            List<Fichier> f = fichiersDe(articles.get(i));
            assertThat(f).as("un seul fichier par élément").hasSize(1);
            assertThat(brut("articles", articles.get(i)).getString("photoFichierId")).isEqualTo(f.get(0).getId());
            assertThat(f.get(0).getSha256()).isEqualTo(StockageFichiersGridFs.sha256Hex(png(1000 + i)));
        }
        assertThat(mongoTemplate.getCollection("fs.files").countDocuments() - depotsAvant).as("250 copies et les 50 orphelins de l'interruption").isEqualTo(250 + 50);
    }

    @Test
    void une_empreinte_divergente_au_premier_essai_est_reprise_au_second() throws Exception {
        ObjectId a1 = inserer("articles", new Document("code", PREFIXE + "E1").append("photo", new Binary(png(501))));
        ObjectId a2 = inserer("articles", new Document("code", PREFIXE + "E2").append("photo", new Binary(png(502))));
        long depotsAvant = mongoTemplate.getCollection("fs.files").countDocuments();
        migration.observer(new FichiersGridFsMigration.Observateur() {
            @Override
            public StockageFichiers.ResultatDepot depot(int element, int essai, StockageFichiers.ResultatDepot d) {
                return element == 2 && essai == 1
                        ? new StockageFichiers.ResultatDepot(d.stockageRef(), d.mimeType(), d.taille() + 1, d.sha256()) : d;
            }
        });

        migration.executer(Map.of());

        for (ObjectId a : List.of(a1, a2)) {
            assertThat(fichiersDe(a)).hasSize(1);
            assertThat(contenu(fichiersDe(a).get(0))).isEqualTo(a.equals(a1) ? png(501) : png(502));
        }
        assertThat(mongoTemplate.getCollection("fs.files").countDocuments() - depotsAvant)
                .as("dépôt fautif du premier essai retiré").isEqualTo(2);
        assertThat(dernierRapport().get("comptages", Document.class).getInteger("echecsCopie")).isZero();
        assertThat(mongoTemplate.count(new Query(Criteria.where("motif").is(FichiersGridFsMigration.ECHEC_COPIE)
                .and("objetId").regex(a2.toHexString())), Rapprochement.class)).isZero();
    }

    @Test
    void octets_gardes_a_cote_d_un_fichier_en_place_copies_une_fois_en_remplace() throws Exception {
        byte[] nouveau = pdf(4000);
        byte[] ancien = pdf(7000);
        StockageFichiers.ResultatDepot depot = stockage.deposer(new java.io.ByteArrayInputStream(nouveau), 0);
        ObjectId article = inserer("articles", new Document("code", PREFIXE + "GARDE").append("ficheTechnique", new Binary(ancien))
                .append("ficheTechniqueMimeType", "application/pdf"));
        Fichier enPlace = mongoTemplate.insert(Fichier.builder().stockageRef(depot.stockageRef()).nomOriginal("v2.pdf")
                .mimeType(depot.mimeType()).taille(depot.taille()).sha256(depot.sha256())
                .proprietaire(new Fichier.Proprietaire(TypeProprietaireFichier.ARTICLE, article.toHexString()))
                .emplacement("ficheTechnique").categorie(CategorieFichier.FICHE_TECHNIQUE).statut(StatutFichier.ACTIF)
                .origine("SAISIE").creeLe(java.time.Instant.now()).build());
        mongoTemplate.getCollection("articles").updateOne(new Document("_id", article),
                new Document("$set", new Document("ficheTechniqueFichierId", enPlace.getId())));

        migration.executer(Map.of());

        List<Fichier> f = fichiersDe(article);
        assertThat(f).hasSize(2);
        Fichier copie = f.stream().filter(x -> !x.getId().equals(enPlace.getId())).findFirst().orElseThrow();
        assertThat(copie.getStatut()).isEqualTo(StatutFichier.REMPLACE);
        assertThat(copie.getRemplacePar()).isEqualTo(enPlace.getId());
        assertThat(contenu(copie)).isEqualTo(ancien);
        assertThat(brut("articles", article).getString("ficheTechniqueFichierId")).as("fichier en place inchangé")
                .isEqualTo(enPlace.getId());

        long nbRapports = rapports();
        migration.executer(Map.of());
        assertThat(fichiersDe(article)).as("copié une seule fois").hasSize(2);
        assertThat(rapports()).isEqualTo(nbRapports);
    }
}
