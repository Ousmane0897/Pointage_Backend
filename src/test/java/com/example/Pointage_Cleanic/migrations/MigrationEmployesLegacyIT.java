package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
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
import org.springframework.data.mongodb.core.query.Update;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code MigrationEmployesLegacyIT} du plan (lot 1 / 1d, B5, conception §3.1) : migrations 0032
 * (rapprochement des fiches legacy) et 0033 (archivage) sur un jeu construit : cas univoques (code
 * agent, matricule avec nom approché, miroir {@code employes}), conflit de champ, nom divergent,
 * rapprochement faible, orphelins ; puis décisions du fichier, 0 cas non résolu, rejeu sans effet ;
 * décision prise à l'écran après l'archivage, appliquée en relisant l'archive.
 *
 * <p>Rapport produit sur le jeu : {@code build/rapports-1d/migration-0032.txt}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationEmployesLegacyIT extends MongoTestContainer {

    private static final String DOSSIERS = "dossiers_employes";
    private static final String COMPLET = EmployesLegacyMigration.EMPLOYES_COMPLET;
    private static final String MIROIR = EmployesLegacyMigration.EMPLOYES;
    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");

    @Autowired
    private EmployesLegacyMigration migration;
    @Autowired
    private ArchivageEmployesLegacyMigration archivage;
    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void preparer() {
        for (String c : List.of(DOSSIERS, COMPLET, MIROIR, "archive_employes_complet", "archive_employes")) {
            mongoTemplate.getCollection(c).drop();
        }
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(
                EmployesLegacyMigration.ID, ArchivageEmployesLegacyMigration.ID)), RapportMigration.COLLECTION);
    }

    private static Date date(int annee, int mois, int jour) {
        return Date.from(LocalDate.of(annee, mois, jour).atStartOfDay(DAKAR).toInstant());
    }

    private void fiche(String id, String matricule, String agentId, String nom, String prenom, Document autres) {
        Document d = new Document("_id", id).append("matricule", matricule).append("agentId", agentId)
                .append("nom", nom).append("prenom", prenom).append("statut", "ACTIF").append("version", 0L);
        d.putAll(autres);
        mongoTemplate.getCollection(DOSSIERS).insertOne(d);
    }

    private void complet(String id, String agentId, String matricule, String nom, String prenom, Document autres) {
        Document d = new Document("_id", id).append("agentId", agentId).append("matricule", matricule)
                .append("nom", nom).append("prenom", prenom);
        d.putAll(autres);
        mongoTemplate.getCollection(COMPLET).insertOne(d);
    }

    private void miroir(String id, String codeSecret, String nom, String prenom, String numero) {
        mongoTemplate.getCollection(MIROIR).insertOne(new Document("_id", id).append("codeSecret", codeSecret)
                .append("agentId", codeSecret).append("nom", nom).append("prenom", prenom).append("numero", numero));
    }

    private void jeu() {
        fiche("d1", "M1", "1001", "Diop", "Awa", new Document());
        fiche("d2", "M2", "1002", "Ndiaye", "Moussa", new Document("telephone", "+221770000002"));
        fiche("d3", "M3", "1003", "Fall", "Ibrahima", new Document("dateNaissance", date(1990, 1, 1)));
        fiche("d4", "M4", "1004", "Sow", "Fatou", new Document("email", "fatou.sow@exemple.test"));
        fiche("d5", "M5", "1005", "Ba", "Omar", new Document());

        // c1 : code agent, même nom → lié, complète téléphone, e-mail, naissance
        complet("c1", "1001", "M1", "Diop", "Awa", new Document("telephone1", "77 111 11 11")
                .append("email", "awa.diop@exemple.test").append("dateNaissance", date(1985, 3, 2)));
        // c2 : code agent inconnu, matricule connu, nom à une lettre près → lié
        complet("c2", "9999", "M2", "Ndiay", "Moussa", new Document("telephone1", "770000002"));
        // c3 : code agent connu, nom identique, naissance différente → CONFLIT_CHAMP
        complet("c3", "1003", "M3", "Fall", "Ibrahima", new Document("dateNaissance", date(1991, 1, 1)));
        // c4 : code agent d'une autre personne → AGENTID_NOM_DIVERGENT
        complet("c4", "1004", "MC4", "Diallo", "Mamadou", new Document());
        // c5 : aucune clé, même e-mail qu'une fiche → RAPPROCHEMENT_FAIBLE (jamais lié seul)
        complet("c5", "8888", "MC5", "Sow", "Fatoumata", new Document("email", "Fatou.Sow@exemple.test"));
        // c6 : rien → ORPHELIN
        complet("c6", "7777", "MC6", "Inconnu", "Personne", new Document());

        // Miroir de pointage : e1 déjà connu par c1 (autre clé, lié aussi), e2 complète un téléphone, e3 orphelin
        miroir("e1", "1001", "Diop", "Awa", "77 111 11 11");
        miroir("e2", "1005", "Ba", "Omar", "70 123 45 67");
        miroir("e3", "6666", "Inconnu", "Agent", null);
    }

    @Test
    void rapproche_rapporte_puis_decisions_appliquees_et_rejeu_sans_effet() throws Exception {
        jeu();
        migration.executer(Map.of());

        // Liens sûrs : idsHistoriques + champs vides complétés, jamais écrasés
        Document d1 = doc("d1");
        assertThat(d1.getList("idsHistoriques", String.class)).containsExactlyInAnyOrder("employes_complet:c1", "employes:e1");
        assertThat(d1.getString("telephone")).isEqualTo("+221771111111");
        assertThat(d1.getString("email")).isEqualTo("awa.diop@exemple.test");
        assertThat(d1.get("dateNaissance")).isEqualTo(date(1985, 3, 2));
        assertThat(doc("d2").getList("idsHistoriques", String.class)).containsExactly("employes_complet:c2");
        assertThat(doc("d2").getString("nom")).as("le nom de la fiche n'est pas écrasé").isEqualTo("Ndiaye");
        assertThat(doc("d5").getString("telephone")).isEqualTo("+221701234567");
        assertThat(doc("d3").get("idsHistoriques")).as("conflit : pas de lien").isNull();
        assertThat(doc("d3").get("dateNaissance")).isEqualTo(date(1990, 1, 1));
        assertThat(doc("d4").get("idsHistoriques")).as("rapprochement faible : jamais lié seul").isNull();
        assertThat(mongoTemplate.getCollection(DOSSIERS).countDocuments()).as("aucune fiche créée ni fusionnée").isEqualTo(5);
        assertThat(mongoTemplate.findById("d1", DossierEmploye.class).getIdsHistoriques()).hasSize(2);

        Document rapport = dernierRapport();
        Map<String, Integer> parMotif = parMotif(rapport);
        assertThat(parMotif).containsExactlyInAnyOrderEntriesOf(Map.of(
                "CONFLIT_CHAMP", 1, "AGENTID_NOM_DIVERGENT", 1, "RAPPROCHEMENT_FAIBLE", 1, "ORPHELIN", 2));
        Document comptages = rapport.get("comptages", Document.class);
        assertThat(comptages.getInteger("lies")).isEqualTo(4);
        assertThat(comptages.getInteger("lusEmployesComplet")).isEqualTo(6);
        assertThat(comptages.getInteger("lusEmployes")).isEqualTo(3);
        assertThat(rapport.toJson()).as("aucune valeur personnelle au rapport")
                .doesNotContain("Diop", "Diallo", "awa.diop", "fatou.sow", "771111111", "MC4");
        List<Document> rejets = rapport.getList("rejets", Document.class);
        assertThat(rejets).anySatisfy(r -> {
            assertThat(r.getString("id")).isEqualTo("c5");
            assertThat(r.getList("candidatsIds", String.class)).containsExactly("d4");
        });

        assertThat(aTraiter()).extracting(Rapprochement::getObjetId).containsExactlyInAnyOrder("c3", "c4", "c5", "c6", "e3");
        assertThat(aTraiter()).allMatch(r -> r.getNature() == NatureRapprochement.FICHE_LEGACY);

        Files.createDirectories(Path.of("build/rapports-1d"));
        StringBuilder sortie = new StringBuilder("Migration 0032 sur le jeu de MigrationEmployesLegacyIT\n")
                .append("1re passe, comptages : ").append(comptages.toJson()).append("\nparMotif : ").append(parMotif).append('\n');

        // Décisions du fichier : tout est tranché
        Map<String, DecisionsMigration.Decision> fichier = Map.of(
                "employes_complet:c3", decision("employes_complet:c3", Action.LIER, "d3"),
                "employes_complet:c4", decision("employes_complet:c4", Action.CREER, null),
                "employes_complet:c5", decision("employes_complet:c5", Action.LIER, "d4"),
                "employes_complet:c6", decision("employes_complet:c6", Action.IGNORER, null),
                "employes:e3", decision("employes:e3", Action.IGNORER, null));
        migration.executer(fichier);
        assertThat(aTraiter()).as("0 cas non résolu une fois les décisions appliquées").isEmpty();
        assertThat(doc("d3").getList("idsHistoriques", String.class)).containsExactly("employes_complet:c3");
        assertThat(doc("d3").get("dateNaissance")).as("lien décidé : rien n'est écrasé").isEqualTo(date(1990, 1, 1));
        assertThat(doc("d4").getList("idsHistoriques", String.class)).containsExactly("employes_complet:c5");
        Document creee = mongoTemplate.getCollection(DOSSIERS)
                .find(new Document("idsHistoriques", "employes_complet:c4")).first();
        assertThat(creee).isNotNull();
        assertThat(creee.getString("matricule")).isEqualTo("MC4");
        assertThat(creee.get("agentId")).as("code agent déjà pris par d4 : non repris").isNull();
        assertThat(creee.getLong("version")).isZero();
        Document comptages2 = dernierRapport().get("comptages", Document.class);
        sortie.append("2e passe (décisions), comptages : ").append(comptages2.toJson()).append('\n');

        // Rejeu (avec ou sans le fichier) : aucune écriture, aucun nouveau rapport
        List<Document> avant = mongoTemplate.findAll(Document.class, DOSSIERS);
        long rapports = mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .countDocuments(new Document("migrationId", EmployesLegacyMigration.ID));
        migration.executer(fichier);
        migration.executer(Map.of());
        assertThat(mongoTemplate.findAll(Document.class, DOSSIERS)).isEqualTo(avant);
        assertThat(mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .countDocuments(new Document("migrationId", EmployesLegacyMigration.ID))).isEqualTo(rapports);

        // Archivage (0033), rejouable
        archivage.executer();
        archivage.executer();
        assertThat(mongoTemplate.collectionExists(COMPLET)).isFalse();
        assertThat(mongoTemplate.collectionExists(MIROIR)).isFalse();
        assertThat(mongoTemplate.getCollection("archive_employes_complet").countDocuments()).isEqualTo(6);
        assertThat(mongoTemplate.getCollection("archive_employes").countDocuments()).isEqualTo(3);
        migration.executer(Map.of());
        assertThat(mongoTemplate.findAll(Document.class, DOSSIERS)).as("rejeu sur l'archive sans effet").isEqualTo(avant);
        sortie.append("0033 : ").append(mongoTemplate.findOne(new Query(Criteria.where("migrationId")
                .is(ArchivageEmployesLegacyMigration.ID)), Document.class, RapportMigration.COLLECTION)
                .get("comptages", Document.class).toJson()).append('\n');
        Files.writeString(Path.of("build/rapports-1d/migration-0032.txt"), sortie.toString());
    }

    /** Un cas tranché à l'écran après l'archivage s'applique en rejouant la 0032 sur l'archive. */
    @Test
    void decision_ecran_apres_archivage_appliquee_depuis_l_archive() {
        fiche("d4", "M4", "1004", "Sow", "Fatou", new Document("email", "fatou.sow@exemple.test"));
        complet("c5", "8888", "MC5", "Sow", "Fatoumata", new Document("email", "fatou.sow@exemple.test"));
        migration.executer(Map.of());
        assertThat(aTraiter()).extracting(Rapprochement::getMotif).containsExactly("RAPPROCHEMENT_FAIBLE");
        archivage.executer();

        mongoTemplate.updateFirst(new Query(Criteria.where("objetId").is("c5")), new Update()
                .set("statut", StatutRapprochement.TRAITE)
                .set("decision", Rapprochement.Decision.builder().action("LIER").cibleId("d4")
                        .motif("Même personne, vérifié par la RH").le(Instant.now()).build()), Rapprochement.class);
        migration.executer(Map.of());
        assertThat(doc("d4").getList("idsHistoriques", String.class)).containsExactly("employes_complet:c5");
    }

    @Test
    void base_sans_legacy_aucune_ecriture() {
        fiche("d1", "M1", "1001", "Diop", "Awa", new Document());
        migration.executer(Map.of());
        archivage.executer();
        assertThat(dernierRapport()).isNull();
        assertThat(mongoTemplate.collectionExists("archive_employes_complet")).isFalse();
    }

    private static DecisionsMigration.Decision decision(String id, Action action, String cible) {
        return new DecisionsMigration.Decision(id, action, cible, "rh", LocalDate.of(2026, 12, 10));
    }

    private List<Rapprochement> aTraiter() {
        return mongoTemplate.find(new Query(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class);
    }

    private static Map<String, Integer> parMotif(Document rapport) {
        Map<String, Integer> m = new TreeMap<>();
        rapport.get("parMotif", Document.class).forEach((k, v) -> m.put(k, (Integer) v));
        return m;
    }

    private Document doc(String id) {
        return mongoTemplate.findById(id, Document.class, DOSSIERS);
    }

    private Document dernierRapport() {
        return mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(EmployesLegacyMigration.ID))
                .with(Sort.by(Sort.Direction.DESC, "le")), Document.class, RapportMigration.COLLECTION);
    }
}
