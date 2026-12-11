package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.testcontainers.containers.Container;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code ops/mongo/rapport-a-blanc-1d.js} (lot 1 / 1d, B10) : joué par {@code mongosh} sur un jeu
 * construit, il annonce, sans rien écrire et sans donnée personnelle, les mêmes comptages et motifs
 * que les migrations 0030, 0031, 0032 et 0034 jouées ensuite sur ce jeu. Sortie :
 * {@code build/rapports-1d/rapport-a-blanc-1d.txt}.
 */
class RapportABlanc1dScriptIT extends SecuriteITBase {

    private static final Pattern LIGNE = Pattern.compile("^\\[(\\d{4})] (\\w+) : (\\d+)$", Pattern.MULTILINE);

    @Autowired private SitesAffectationsMigration sitesAffectations;
    @Autowired private DossiersNormalisationMigration normalisation;
    @Autowired private EmployesLegacyMigration legacy;
    @Autowired private ComptesRapprochementMigration comptes;
    @Autowired private ArchivageEmployesLegacyMigration archivage;

    /** Base partagée par la suite : rien ne doit rester après ce test (fiches, comptes, cas, archives). */
    @AfterEach
    void nettoyer() {
        for (String c : List.of("dossiers_employes", "employes_complet", "employes", "archive_employes_complet",
                "archive_employes", "rapprochements")) {
            mongoTemplate.getCollection(c).drop();
        }
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("_id", new Document("$regex", "^rab-")));
        mongoTemplate.remove(new Query(Criteria.where("_id").regex("^rab-")), Compte.class);
        mongoTemplate.getCollection(RapportMigration.COLLECTION).deleteMany(new Document());
    }

    private void jeu() {
        for (String c : List.of("dossiers_employes", "employes_complet", "employes", "archive_employes_complet",
                "archive_employes", "archive_utilisateur", "rapprochements")) {
            mongoTemplate.getCollection(c).drop();
        }
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document());
        mongoTemplate.remove(new Query(Criteria.where("aRelier").is(true)), Compte.class);
        mongoTemplate.remove(new Query(Criteria.where("_id").regex("^rab-")), Compte.class);
        mongoTemplate.getCollection(RapportMigration.COLLECTION).deleteMany(new Document());

        mongoTemplate.getCollection("sites_clients").insertMany(List.of(
                new Document("_id", "rab-s1").append("code", "RAB1").append("nom", "Plateau"),
                new Document("_id", "rab-s2").append("code", "RAB2").append("nom", "Almadies A"),
                new Document("_id", "rab-s3").append("code", "RAB3").append("nom", "Almadies A")));
        Date naissance = Date.from(Instant.parse("1990-01-01T00:00:00Z"));
        Date passe = Date.from(Instant.parse("2020-01-01T00:00:00Z"));
        mongoTemplate.getCollection("dossiers_employes").insertMany(List.of(
                fiche("rab-f1", "M1", "1001", "Diop", "Awa").append("telephone", "77 111 11 11").append("email", "awa@exemple.test")
                        .append("affectations", List.of(new Document("site", "Plateau"))),
                fiche("rab-f2", "M2", null, "Sy", "Binta").append("telephone", "+221771111111"),
                fiche("rab-f3", "M3", null, "Ba", "Ali").append("telephone", "12345")
                        .append("affectations", List.of(new Document("site", "almadies a"))),
                fiche("rab-f4", "M4", "1004", "Fall", "Modou").append("dateNaissance", naissance).append("telephone", "780000004"),
                fiche("rab-f5", "M5", null, "FALL", "Modou").append("dateNaissance", naissance)
                        .append("affectations", List.of(new Document("site", "Ancien site").append("dateSortie", passe),
                                new Document("site", "Plateau"))),
                fiche("rab-f6", "M6", null, "Kane", "Fatou").append("email", "b@exemple.test").append("telephone", "770000006")));
        mongoTemplate.getCollection("employes_complet").insertMany(List.of(
                new Document("_id", "l1").append("agentId", "1004").append("nom", "Fall").append("prenom", "Modou"),
                new Document("_id", "l2").append("agentId", "1001").append("nom", "Ndiaye").append("prenom", "Ousmane"),
                new Document("_id", "l3").append("matricule", "M6").append("nom", "Kane").append("prenom", "Fatou")
                        .append("email", "autre@exemple.test"),
                new Document("_id", "l4").append("nom", "Inconnu").append("prenom", "Un").append("telephone1", "770000006"),
                new Document("_id", "l5").append("nom", "Inconnu").append("prenom", "Deux")));
        mongoTemplate.getCollection("employes").insertOne(
                new Document("_id", "e1").append("codeSecret", "1004").append("nom", "Fall").append("prenom", "Modou"));
        mongoTemplate.save(compte("rab-c0", "deja@exemple.test", null, "rab-f1", false));
        mongoTemplate.save(compte("rab-c1", "b@exemple.test", null, null, true));
        mongoTemplate.save(compte("rab-c2", "zzz@exemple.test", null, null, true));
        mongoTemplate.save(compte("rab-c3", "c3@exemple.test", "78 000 00 04", null, true));
        mongoTemplate.save(compte("rab-c4", "awa@exemple.test", null, null, true));
    }

    private static Document fiche(String id, String matricule, String agentId, String nom, String prenom) {
        Document d = new Document("_id", id).append("matricule", matricule).append("nom", nom).append("prenom", prenom)
                .append("statut", "ACTIF").append("version", 0L);
        if (agentId != null) {
            d.append("agentId", agentId);
        }
        return d;
    }

    private static Compte compte(String id, String email, String telephone, String employeId, boolean aRelier) {
        return Compte.builder().id(id).type(TypeCompte.INTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, telephone)).employeId(employeId)
                .perimetre(new Compte.Perimetre()).actif(true).aRelier(aRelier).creeLe(Instant.now()).build();
    }

    @Test
    void le_rapport_a_blanc_annonce_ce_que_feront_les_migrations() throws Exception {
        jeu();
        long avant = mongoTemplate.getCollection("dossiers_employes").countDocuments(new Document("version", 0L));
        // Comptes INTERNE laissés par d'autres tests de la suite (base partagée) : hors du jeu, comptés à part.
        Document autres = new Document("type", "INTERNE").append("_id", new Document("$not", Pattern.compile("^rab-")));
        long autresSansFiche = mongoTemplate.getCollection("comptes").countDocuments(new Document(autres).append("employeId", null));
        long autresAvecFiche = mongoTemplate.getCollection("comptes").countDocuments(new Document(autres).append("employeId", new Document("$ne", null)));
        String sortie = jouer("rapport-a-blanc-1d.js");
        assertThat(sortie).as("aucune donnée personnelle").doesNotContain("exemple.test", "Diop", "77111", "M6");
        assertThat(mongoTemplate.getCollection("rapprochements").countDocuments()).as("lecture seule").isZero();
        assertThat(mongoTemplate.getCollection("dossiers_employes").countDocuments(new Document("version", 0L))).isEqualTo(avant);

        Map<String, Integer> blanc = new TreeMap<>();
        Matcher m = LIGNE.matcher(sortie);
        while (m.find()) {
            blanc.put(m.group(1) + "." + m.group(2), Integer.parseInt(m.group(3)));
        }

        sitesAffectations.executer(Map.of());
        normalisation.executer(Map.of());
        legacy.executer(Map.of());
        comptes.executer(Map.of());
        archivage.executer();

        Document r30 = rapport(SitesAffectationsMigration.ID), r31 = rapport(DossiersNormalisationMigration.ID);
        Document r32 = rapport(EmployesLegacyMigration.ID), r34 = rapport(ComptesRapprochementMigration.ID);
        verifier(blanc, "0030", r30, List.of("rattachees", "affectationsNonRattachees", "affectationsEnCoursNonRattachees",
                "libellesHistoriquesSeulement"), List.of("SITE_AMBIGU", "SITE_INCONNU"));
        verifier(blanc, "0031", r31, List.of("fiches", "telephonesNormalises", "telephonesRetiresDoublon"),
                List.of("TELEPHONE_NON_NORMALISABLE", "TELEPHONE_EN_DOUBLE", "DOUBLON_MATRICULE", "DOUBLON_AGENT_ID", "DOUBLON_NOM_NAISSANCE"));
        verifier(blanc, "0032", r32, List.of("lies", "lusEmployesComplet", "lusEmployes"),
                List.of("AGENTID_NOM_DIVERGENT", "MATRICULE_NOM_DIVERGENT", "CONFLIT_CHAMP", "RAPPROCHEMENT_FAIBLE", "ORPHELIN"));
        verifier(blanc, "0034", r34, List.of("comptesARelier", "lieParCritereMatricule", "lieParCritereEmail", "lieParCritereTelephone"),
                List.of("AUCUNE_FICHE", "FICHES_MULTIPLES", "CRITERES_CONTRADICTOIRES", "FICHE_DEJA_LIEE"));

        // Contrôles après migration (annexe 1d) : les « attendu 0 » valent 0, l'effectif en cours est inchangé
        String controles = jouer("controles-apres-1d.js");
        assertThat(controles).doesNotContain("exemple.test", "Diop");
        Matcher z = Pattern.compile("^(\\w+) \\(attendu 0\\) : (\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nZero = 0;
        while (z.find()) {
            long attendu = switch (z.group(1)) {
                case "comptesInterneSansFicheHorsAttente" -> autresSansFiche;
                case "comptesVersFicheInexistante" -> autresAvecFiche;
                default -> 0;
            };
            assertThat(z.group(2)).as(z.group(1)).isEqualTo(String.valueOf(attendu));
            nZero++;
        }
        assertThat(nZero).isEqualTo(5);
        assertThat(controles).contains("affectationsEnCours : " + blanc.get("0030.affectationsEnCours"))
                .contains("rapprochementsComptesEnAttente : 2").contains("rapprochementsLibellesEnAttente : 1");

        // Le jeu exerce bien chaque règle
        assertThat(blanc).containsEntry("0030.SITE_AMBIGU", 1).containsEntry("0031.TELEPHONE_EN_DOUBLE", 1)
                .containsEntry("0031.DOUBLON_NOM_NAISSANCE", 1).containsEntry("0032.lies", 2)
                .containsEntry("0032.CONFLIT_CHAMP", 1).containsEntry("0032.RAPPROCHEMENT_FAIBLE", 1)
                .containsEntry("0034.lieParCritereTelephone", 1).containsEntry("0034.FICHE_DEJA_LIEE", 1);
    }

    private String jouer(String script) throws Exception {
        MongoTestContainer.conteneur().copyFileToContainer(
                MountableFile.forHostPath("ops/mongo/" + script), "/tmp/" + script);
        String uri = "mongodb://localhost:27017/" + mongoTemplate.getDb().getName() + "?directConnection=true";
        Container.ExecResult r = MongoTestContainer.conteneur().execInContainer("mongosh", uri, "--quiet", "--file", "/tmp/" + script);
        assertThat(r.getExitCode()).as(r.getStderr()).isZero();
        Files.createDirectories(Path.of("build/rapports-1d"));
        Files.writeString(Path.of("build/rapports-1d/" + script.replace(".js", ".txt")), r.getStdout());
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
        Document d = mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(id)).with(Sort.by(Sort.Direction.DESC, "le")),
                Document.class, RapportMigration.COLLECTION);
        assertThat(d).as("rapport " + id).isNotNull();
        return d;
    }
}
