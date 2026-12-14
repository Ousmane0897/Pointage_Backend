package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migrations 0035 à 0038 (1d-2) sur des jeux construits : cas univoques, comptes, fiches et références
 * mortes ; comptages par motif ; rapport sans donnée personnelle (identifiants seuls) ; rejeu sans
 * effet sur les données. Les collections touchées sont vidées pour le test puis restaurées.
 *
 * <p>Rapports produits sur les jeux : {@code build/rapports-1d2/migration-00xx.txt}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class ConvergenceMigrationsIT extends MongoTestContainer {

    private static final List<String> COLLECTIONS = List.of("dossiers_employes", "comptes", "terrain_controles",
            "sanctions", "besoins_formation", "evaluations_periodiques", "production_chimie_ordres_fabrication",
            "production_chimie_controles_qualite", "terrain_evenements_materiel", "terrain_maintenances_programmees");
    /** Données personnelles du jeu : aucune ne doit apparaître dans un rapport. */
    private static final List<String> PERSONNELLES = List.of("Ndiaye", "Awa", "Fall", "Moussa", "Sarr", "Fatou",
            "Diop", "Chef d'équipe", "awa.ndiaye", "@exemple.test");

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private ReferencesPiecesMigration m0035;
    @Autowired private ControlesTerrainControleurMigration m0036;
    @Autowired private ComptesIdentiteFicheMigration m0037;
    @Autowired private DossiersSuperieurNomMigration m0038;

    private final Map<String, List<Document>> sauvegarde = new HashMap<>();

    @BeforeEach
    void preparer() {
        for (String c : COLLECTIONS) {
            List<Document> docs = new ArrayList<>();
            mongoTemplate.getCollection(c).find().forEach(docs::add);
            sauvegarde.put(c, docs);
            mongoTemplate.getCollection(c).deleteMany(new Document());
        }
        retirerRapports();
        fiche("f1", "Ndiaye", "Awa", "mort-sup", "Chef d'équipe");
        fiche("f2", "Fall", "Moussa", "f1", "Awa Ndiaye");
        fiche("f3", "Sarr", "Fatou", "f3", null);
        fiche("f4", "Diop", "Ibou", null, null);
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
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(ReferencesPiecesMigration.ID,
                ControlesTerrainControleurMigration.ID, ComptesIdentiteFicheMigration.ID, DossiersSuperieurNomMigration.ID)),
                RapportMigration.COLLECTION);
    }

    private void fiche(String id, String nom, String prenom, String superieurId, String superieurNom) {
        Document d = new Document("_id", id).append("matricule", "CV-" + id).append("nom", nom).append("prenom", prenom)
                .append("statut", "ACTIF").append("version", 0L);
        if (superieurId != null) d.append("superieurHierarchiqueId", superieurId);
        if (superieurNom != null) d.append("superieurHierarchiqueNom", superieurNom);
        mongoTemplate.getCollection("dossiers_employes").insertOne(d);
    }

    private void inserer(String collection, Document... docs) {
        mongoTemplate.getCollection(collection).insertMany(List.of(docs));
    }

    private static Document doc(String id, String champ, String valeur) {
        return new Document("_id", id).append(champ, valeur);
    }

    private static Document compte(String id, String type, String employeId, boolean aRelier) {
        Document d = new Document("_id", id).append("type", type).append("actif", true).append("aRelier", aRelier)
                .append("identifiants", new Document("email", id + "@exemple.test"))
                .append("prenom", "Awa").append("nom", "Ndiaye").append("poste", "Chef d'équipe");
        if (employeId != null) d.append("employeId", employeId);
        return d;
    }

    /** Toutes les collections du jeu, triées : l'état complet des données. */
    private Map<String, List<String>> photographier() {
        Map<String, List<String>> photo = new TreeMap<>();
        for (String c : COLLECTIONS) {
            List<String> docs = new ArrayList<>();
            mongoTemplate.getCollection(c).find().forEach(d -> docs.add(d.toJson()));
            docs.sort(String::compareTo);
            photo.put(c, docs);
        }
        return photo;
    }

    private List<Document> rapports(String id) {
        return mongoTemplate.find(new Query(Criteria.where("migrationId").is(id)), Document.class, RapportMigration.COLLECTION);
    }

    /** Vérifie l'absence de donnée personnelle, écrit la sortie et rend le rapport. */
    private Document rapportUnique(String id) throws IOException {
        List<Document> r = rapports(id);
        assertThat(r).as("un rapport pour " + id).hasSize(1);
        String json = r.get(0).toJson();
        PERSONNELLES.forEach(p -> assertThat(json).as("rapport " + id + " sans donnée personnelle").doesNotContain(p));
        Path sortie = Path.of("build/rapports-1d2/migration-" + id.substring(0, 4) + ".txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, "Migration " + id + " sur le jeu de ConvergenceMigrationsIT\n"
                + "comptages : " + ((Document) r.get(0).get("comptages")).toJson() + "\n"
                + "parMotif : " + ((Document) r.get(0).get("parMotif")).toJson() + "\n");
        return r.get(0);
    }

    private static Map<String, Object> parMotif(Document rapport) {
        return new TreeMap<>((Document) rapport.get("parMotif"));
    }

    private static Map<String, Object> comptages(Document rapport) {
        return new TreeMap<>((Document) rapport.get("comptages"));
    }

    @Test
    void m0035_controle_des_references_sans_aucune_ecriture() throws IOException {
        inserer("sanctions", doc("s1", "employeId", "f1"), doc("s2", "employeId", "mort-1"));
        inserer("besoins_formation", doc("b1", "employeId", "f2"), new Document("_id", "b2"));
        inserer("evaluations_periodiques", doc("e1", "employeId", "f1").append("evaluateurId", "mort-2"));
        inserer("production_chimie_ordres_fabrication", doc("o1", "operateurResponsableId", "f2").append("numero", "OF-CV-1"),
                doc("o2", "operateurResponsableId", "").append("numero", "OF-CV-2"));
        inserer("production_chimie_controles_qualite", doc("c1", "controleurId", "mort-3"));
        inserer("terrain_evenements_materiel", doc("v1", "technicienEmployeId", "mort-4"));
        inserer("terrain_maintenances_programmees", doc("p1", "technicienEmployeId", "f3"));
        Map<String, List<String>> avant = photographier();

        m0035.executer();

        assertThat(photographier()).as("aucune écriture").isEqualTo(avant);
        Document r = rapportUnique(ReferencesPiecesMigration.ID);
        assertThat(parMotif(r)).isEqualTo(Map.of("REFERENCE_MORTE", 4));
        assertThat(comptages(r)).containsEntry("controleesSanctionsEmployeid", 2)
                .containsEntry("mortesSanctionsEmployeid", 1)
                .containsEntry("controleesEvaluationsPeriodiquesEvaluateurid", 1)
                .containsEntry("mortesEvaluationsPeriodiquesEvaluateurid", 1)
                .containsEntry("controleesProductionChimieOrdresFabricationOperateurresponsableid", 1);
        assertThat(r.getList("rejets", Document.class)).extracting(d -> d.getString("id"))
                .containsExactlyInAnyOrder("s2", "e1", "c1", "v1");
    }

    @Test
    void m0035_sans_reference_morte_pas_de_rapport() {
        inserer("sanctions", doc("s1", "employeId", "f1"));
        m0035.executer();
        assertThat(rapports(ReferencesPiecesMigration.ID)).isEmpty();
    }

    @Test
    void m0036_controles_terrain_compte_vers_fiche() throws IOException {
        inserer("comptes", compte("k1", "INTERNE", "f1", false), compte("k2", "INTERNE", null, false),
                compte("k3", "INTERNE", "fiche-disparue", false));
        inserer("terrain_controles",
                doc("t1", "controleurEmployeId", "f2").append("controleurNom", "Moussa Fall"),
                doc("t2", "controleurEmployeId", "k1").append("controleurNom", "Awa Ndiaye"),
                doc("t3", "controleurEmployeId", "k2"),
                doc("t4", "controleurEmployeId", "k3"),
                doc("t5", "controleurEmployeId", "mort-5"),
                new Document("_id", "t6"));

        m0036.executer();

        Document r = rapportUnique(ControlesTerrainControleurMigration.ID);
        assertThat(parMotif(r)).isEqualTo(Map.of("COMPTE_SANS_FICHE", 2, "REFERENCE_MORTE", 1));
        assertThat(comptages(r)).isEqualTo(Map.of("compteVersFiche", 1, "compteSansFiche", 2, "referencesMortes", 1));
        Document t1 = controle("t1");
        assertThat(t1.getString("controleurEmployeId")).isEqualTo("f2");
        assertThat(t1.containsKey("saisiParCompteId")).isFalse();
        Document t2 = controle("t2");
        assertThat(t2.getString("saisiParCompteId")).isEqualTo("k1");
        assertThat(t2.getString("controleurEmployeId")).isEqualTo("f1");
        assertThat(t2.getString("controleurNom")).as("instantané historique gardé").isEqualTo("Awa Ndiaye");
        assertThat(controle("t3").getString("saisiParCompteId")).isEqualTo("k2");
        assertThat(controle("t3").containsKey("controleurEmployeId")).isFalse();
        assertThat(controle("t4").containsKey("controleurEmployeId")).isFalse();
        assertThat(controle("t5").getString("controleurEmployeId")).as("référence morte laissée telle quelle").isEqualTo("mort-5");

        Map<String, List<String>> apres = photographier();
        m0036.executer();
        assertThat(photographier()).as("rejeu sans effet").isEqualTo(apres);
    }

    private Document controle(String id) {
        return mongoTemplate.getCollection("terrain_controles").find(new Document("_id", id)).first();
    }

    private Document compteEnBase(String id) {
        return mongoTemplate.getCollection("comptes").find(new Document("_id", id)).first();
    }

    @Test
    void m0037_comptes_identite_effacee_si_fiche() throws IOException {
        inserer("comptes",
                compte("k1", "INTERNE", "f1", false),
                compte("k2", "AGENT", "f2", false),
                compte("k3", "AGENT", "mort-6", false),
                compte("k4", "INTERNE", null, true),
                compte("k5", "EXTERNE", "f3", false),
                compte("k6", "TECHNIQUE", null, false),
                compte("k7", "INTERNE", null, false));

        m0037.executer();

        Document r = rapportUnique(ComptesIdentiteFicheMigration.ID);
        assertThat(parMotif(r)).isEqualTo(Map.of("REFERENCE_MORTE", 1));
        assertThat(comptages(r)).isEqualTo(Map.of("identiteEffacee", 2, "aRelierLaisses", 1, "referencesMortes", 1));
        for (String id : List.of("k1", "k2")) {
            assertThat(compteEnBase(id)).as(id).doesNotContainKeys("prenom", "nom", "poste");
        }
        for (String id : List.of("k3", "k4", "k5", "k6", "k7")) {
            assertThat(compteEnBase(id).getString("nom")).as(id + " garde ses champs").isEqualTo("Ndiaye");
        }

        Map<String, List<String>> apres = photographier();
        m0037.executer();
        assertThat(photographier()).as("rejeu sans effet").isEqualTo(apres);
    }

    @Test
    void m0038_nom_du_superieur_efface_references_rapportees() throws IOException {
        m0038.executer();

        Document r = rapportUnique(DossiersSuperieurNomMigration.ID);
        assertThat(parMotif(r)).isEqualTo(Map.of("REFERENCE_MORTE", 1, "SUPERIEUR_SOI_MEME", 1));
        assertThat(comptages(r)).isEqualTo(Map.of("nomsEffaces", 2, "referencesMortes", 1, "superieurSoiMeme", 1));
        assertThat(mongoTemplate.getCollection("dossiers_employes")
                .countDocuments(new Document("superieurHierarchiqueNom", new Document("$exists", true)))).isZero();
        assertThat(mongoTemplate.getCollection("dossiers_employes").find(new Document("_id", "f1")).first()
                .getString("superieurHierarchiqueId")).as("laissé tel quel").isEqualTo("mort-sup");

        Map<String, List<String>> apres = photographier();
        m0038.executer();
        assertThat(photographier()).as("rejeu sans effet").isEqualTo(apres);
    }

    @Test
    void base_sans_cas_aucun_rapport() {
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document());
        m0035.executer();
        m0036.executer();
        m0037.executer();
        m0038.executer();
        assertThat(rapports(ReferencesPiecesMigration.ID)).isEmpty();
        assertThat(rapports(ControlesTerrainControleurMigration.ID)).isEmpty();
        assertThat(rapports(ComptesIdentiteFicheMigration.ID)).isEmpty();
        assertThat(rapports(DossiersSuperieurNomMigration.ID)).isEmpty();
    }
}
