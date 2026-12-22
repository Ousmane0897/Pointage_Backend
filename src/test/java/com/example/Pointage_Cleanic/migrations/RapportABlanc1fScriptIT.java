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
 * {@code ops/mongo/rapport-a-blanc-1f.js} et {@code controles-apres-1f.js} (1f, B10) : joués par
 * {@code mongosh} sur un jeu construit, le premier annonce, sans rien écrire et sans raison sociale,
 * RIB ni numéro, les comptages et motifs des migrations 0049 à 0053 jouées ensuite dans l'ordre du
 * basculement (un fournisseur repris sur l'article par la 0050 est vu par sa reprise) ; le second
 * vérifie l'état d'après. Les collections touchées sont vidées pour le test puis restaurées.
 * Sorties : {@code build/rapports-1f/}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class RapportABlanc1fScriptIT extends MongoTestContainer {

    private static final Pattern LIGNE = Pattern.compile("^\\[(\\w+)] (\\w+) : (-?\\d+)$", Pattern.MULTILINE);
    private static final List<String> COLLECTIONS = List.of("sites_clients", "stockv2_bons_sortie", "stockv2_chantiers",
            "clients", "fournisseurs", "contrats_clients", "compteurs_referentiels", "stockv2_bons_entree", "articles",
            "production_chimie_mouvements_stock", "production_chimie_matieres_premieres", "produits_phyto",
            "categories_professionnelles", "dossiers_employes", "bulletins_paie", "stockv2_etats_stock", "rapprochements");
    private static final String SECRET = "rb1f-";

    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private ClientsRepriseMigration m0049;
    @Autowired private FournisseursRepriseMigration m0050;
    @Autowired private GrilleVersionsMigration m0051;
    @Autowired private GrilleChampsPaieMigration m0052;
    @Autowired private EmployesModePaiementMigration m0053;

    private final Map<String, List<Document>> sauvegarde = new HashMap<>();
    private final ObjectId siteSonatel = new ObjectId();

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
        mongoTemplate.remove(new Query(Criteria.where("migrationId").regex("^(0049|005[0-3])-")), RapportMigration.COLLECTION);
    }

    private void jeu() {
        // Clients : deux graphies proches de Sonatel, Orange avec et sans accent, un site sans raison sociale,
        // deux fiches existantes de même nom (le chantier qui les cite reste en attente)
        mongoTemplate.getCollection("sites_clients").insertMany(List.of(
                new Document("_id", siteSonatel).append("nom", SECRET + "s1").append("raisonSociale", "SONATEL SA").append("actif", true),
                new Document("nom", SECRET + "s2").append("raisonSociale", "Sonatel S.A.").append("actif", true),
                new Document("nom", SECRET + "s3").append("raisonSociale", "Orange Sénégal").append("actif", true),
                new Document("nom", SECRET + "s4").append("actif", true),
                new Document("nom", SECRET + "s5").append("raisonSociale", " ").append("actif", false)));
        mongoTemplate.getCollection("stockv2_bons_sortie").insertMany(List.of(
                new Document("destinataire", new Document("type", "CLIENT").append("clientNom", "ORANGE SENEGAL")),
                new Document("destinataire", new Document("type", "CLIENT").append("clientNom", "Total Energies")),
                new Document("destinataire", new Document("type", "SITE").append("clientNom", "Rb1f ignore"))));
        mongoTemplate.getCollection("stockv2_chantiers").insertMany(List.of(
                new Document("reference", SECRET + "c1").append("client", "Total Energies"),
                new Document("reference", SECRET + "c2").append("client", "Sonatel SA"),
                new Document("reference", SECRET + "c3").append("client", "DAKAR DEM DIKK")));
        mongoTemplate.getCollection("clients").insertMany(List.of(
                new Document("code", "CLI-0101").append("raisonSociale", "Dakar Dem Dikk").append("actif", true),
                new Document("code", "CLI-0102").append("raisonSociale", "Dakar Dem Dikk").append("actif", true)));

        // Fournisseurs : article sans fournisseur repris de sa matière première, article divergent,
        // matière première encore sans article, origine déjà présente, réception chimie
        ObjectId soude = new ObjectId(), javel = new ObjectId(), fongicide = new ObjectId();
        mongoTemplate.getCollection("articles").insertMany(List.of(
                article(soude, "Chimex", 100), article(javel, null, 250), article(fongicide, "Agri Plus", 0),
                article(new ObjectId(), null, 0)));
        mongoTemplate.getCollection("stockv2_etats_stock").insertMany(List.of(
                new Document("produitId", soude.toHexString()).append("siteId", null).append("quantite", 10.5),
                new Document("produitId", javel.toHexString()).append("siteId", SECRET + "x").append("quantite", 2.0)));
        mongoTemplate.getCollection("production_chimie_matieres_premieres").insertMany(List.of(
                new Document("articleId", javel.toHexString()).append("fournisseur", "Chimex SARL"),
                new Document("articleId", soude.toHexString()).append("fournisseur", "Autre Chimie"),
                new Document("fournisseur", "Socochim"),
                new Document("fournisseur", "Chimex").append("fournisseurOrigine", "Chimex ancien")));
        mongoTemplate.getCollection("produits_phyto").insertMany(List.of(
                new Document("articleId", fongicide.toHexString()).append("fournisseur", "agri plus"),
                new Document("nomCommercialOrigine", SECRET + "p2")));
        mongoTemplate.getCollection("stockv2_bons_entree").insertMany(List.of(
                new Document("fournisseur", "CHIMEX"), new Document("fournisseur", "Chimex SARL"), new Document("fournisseur", "")));
        mongoTemplate.getCollection("production_chimie_mouvements_stock").insertOne(new Document("fournisseur", "Socochim"));

        // Grilles et employés : un employé actif (RIB et banque recopiables), plusieurs, aucun ;
        // deux numéros IPRES différents ; une grille déjà datée ; deux grilles sans régime IPRES (absent, vide)
        mongoTemplate.getCollection("categories_professionnelles").insertMany(List.of(
                new Document("code", "RB1F-A").append("salaireBase", 150_000L).append("regimeIpres", "REGIME_GENERAL")
                        .append("numeroIpres", "IPRES-RB1F-1")
                        .append("numeroCss", "CSS-RB1F-1").append("rib", "SN-RIB-RB1F-G1").append("banque", "CBAO"),
                new Document("code", "RB1F-B").append("salaireBase", 200_000L).append("regimeIpres", "REGIME_COMPLEMENTAIRE")
                        .append("numeroIpres", "IPRES-RB1F-2")
                        .append("rib", "SN-RIB-RB1F-G2"),
                new Document("code", "RB1F-C").append("salaireBase", 90_000L).append("banque", "BHS"),
                new Document("code", "RB1F-D").append("regimeIpres", "").append("versions", List.of()).append("version", 0L)));
        mongoTemplate.getCollection("dossiers_employes").insertMany(List.of(
                employe("RB1F-A", "ACTIF").append("rib", "SN-RIB-RB1F-E1").append("banque", "SGBS"),
                employe("RB1F-B", "ACTIF").append("banque", "BICIS"),
                employe("RB1F-B", "EN_PERIODE_ESSAI").append("rib", "SN-RIB-RB1F-E3")
                        .append("modePaiement", new Document("type", "ESPECES")),
                employe("RB1F-B", "SORTI")));
        mongoTemplate.getCollection("bulletins_paie").insertMany(List.of(
                new Document("statut", "VALIDE").append("salaireBrut", 345_000L).append("netAPayer", 313_180L)
                        .append("rib", "SN-RIB-RB1F-BUL"),
                new Document("statut", "BROUILLON").append("salaireBrut", 120_000L).append("netAPayer", 110_500L)));
    }

    private static Document article(ObjectId id, String fournisseur, long prix) {
        Document d = new Document("_id", id).append("code", SECRET + id.toHexString()).append("prixUnitaire", prix)
                .append("actif", true).append("version", 0L);
        if (fournisseur != null) d.append("fournisseurPrincipal", fournisseur);
        return d;
    }

    private static Document employe(String categorie, String statut) {
        return new Document("matricule", SECRET + new ObjectId().toHexString()).append("categorieCode", categorie)
                .append("statut", statut);
    }

    @Test
    void le_rapport_a_blanc_annonce_ce_que_feront_les_migrations_et_les_controles_d_apres_concordent() throws Exception {
        jeu();
        String sortie = jouer("rapport-a-blanc-1f.js");
        assertThat(sortie).as("ni raison sociale, ni RIB, ni numéro")
                .doesNotContain(SECRET, "Sonatel", "SONATEL", "Chimex", "SN-RIB", "IPRES-RB1F", "CBAO", "RB1F");
        assertThat(mongoTemplate.getCollection("clients").countDocuments()).as("lecture seule").isEqualTo(2);

        Map<String, Integer> blanc = new TreeMap<>();
        Matcher m = LIGNE.matcher(sortie);
        while (m.find()) {
            blanc.put(m.group(1) + "." + m.group(2), Integer.parseInt(m.group(3)));
        }

        m0049.executer(Map.of());
        m0050.executer(Map.of());
        m0051.executer();
        m0052.executer(Map.of());
        m0053.executer();

        verifier(blanc, "0049", List.of("lusSites", "lusBonsSortie", "lusChantiers", "rattachesSites", "rattachesBonsSortie",
                "rattachesChantiers", "fichesCreees", "fichesProches", "sitesSansClient"), List.of("TIERS_AMBIGU"));
        verifier(blanc, "0050", List.of("fournisseurReprisMatieresPremieres", "fournisseurReprisPhyto",
                "fournisseurDivergentMatieresPremieres", "fournisseurDivergentPhyto", "fournisseurRenommeMatieresPremieres",
                "fournisseurRenommePhyto", "origineDejaPresenteMatieresPremieres", "origineDejaPresentePhyto",
                "lusBonsEntree", "lusArticles", "lusReceptionsChimie", "rattachesBonsEntree", "rattachesArticles",
                "rattachesReceptionsChimie", "fichesCreees", "fichesProches"), List.of("TIERS_AMBIGU"));
        verifier(blanc, "0051", List.of("grillesVersionnees", "paieOrigineNumeroipres", "paieOrigineNumerocss",
                "paieOrigineRib", "paieOrigineBanque"), List.of());
        verifier(blanc, "0052", List.of("champsATrancher"), List.of());
        verifier(blanc, "0053", List.of("fichesTraitees", "modePaiementVirement", "modePaiementDejaPresent", "banqueSansRib"),
                List.of());

        // Le jeu exerce chaque règle
        assertThat(blanc)
                .containsEntry("0049.lusSites", 3).containsEntry("0049.lusBonsSortie", 2).containsEntry("0049.lusChantiers", 3)
                .containsEntry("0049.fichesCreees", 4).containsEntry("0049.fichesProches", 1)
                .containsEntry("0049.TIERS_AMBIGU", 1).containsEntry("0049.sitesSansClient", 1)
                .containsEntry("0050.fournisseurReprisMatieresPremieres", 1)
                .containsEntry("0050.fournisseurDivergentMatieresPremieres", 1).containsEntry("0050.divergents", 1)
                .containsEntry("0050.fournisseurRenommeMatieresPremieres", 3).containsEntry("0050.fournisseurRenommePhyto", 1)
                .containsEntry("0050.origineDejaPresenteMatieresPremieres", 1)
                .containsEntry("0050.lusBonsEntree", 2).containsEntry("0050.lusArticles", 3)
                .containsEntry("0050.lusReceptionsChimie", 1).containsEntry("0050.fichesCreees", 6)
                .containsEntry("0050.fichesProches", 2).containsEntry("0050.extensionsSansArticle", 2)
                .containsEntry("0051.grillesVersionnees", 3).containsEntry("0051.paieOrigineNumeroipres", 2).containsEntry("0051.paieOrigineNumerocss", 1)
                .containsEntry("0052.champsATrancher", 7)
                .containsEntry("0052.ribUnEmployeActif", 1).containsEntry("0052.ribPlusieursEmployesActifs", 1)
                .containsEntry("0052.banqueUnEmployeActif", 1).containsEntry("0052.banqueAucunEmployeActif", 1)
                .containsEntry("0052.numeroIpresValeursDistinctes", 2).containsEntry("0052.numeroCssValeursDistinctes", 1)
                .containsEntry("0053.fichesTraitees", 3).containsEntry("0053.modePaiementVirement", 1)
                .containsEntry("0053.modePaiementDejaPresent", 1).containsEntry("0053.banqueSansRib", 1)
                .containsEntry("avant.valeurStock", 1550).containsEntry("avant.bulletinsNombre", 2)
                .containsEntry("avant.bulletinsSommeSalaireBrut", 465_000).containsEntry("avant.bulletinsSommeNetAPayer", 423_680)
                .containsEntry("avant.bulletinsAvecRib", 1).containsEntry("avant.grillesSansRegimeIpres", 2);
        assertThat(blanc.get("0050.divergents")).isEqualTo((int) mongoTemplate.getCollection("rapprochements")
                .countDocuments(new Document("motif", FournisseursRepriseMigration.FOURNISSEUR_DIVERGENT)));

        // Un contrat saisi après la reprise liste le site qui le désigne
        Document sonatel = mongoTemplate.getCollection("sites_clients").find(new Document("_id", siteSonatel)).first();
        ObjectId contrat = new ObjectId();
        mongoTemplate.getCollection("contrats_clients").insertOne(new Document("_id", contrat)
                .append("clientId", sonatel.getString("clientId"))
                .append("sites", List.of(new Document("siteId", siteSonatel.toHexString()).append("effectifPrevu", 2))));
        mongoTemplate.getCollection("sites_clients").updateOne(new Document("_id", siteSonatel),
                new Document("$set", new Document("contratClientId", contrat.toHexString())));

        // Contrôles après migration : les « attendu 0 » valent 0, les autres égalent le rapport à blanc
        String controles = jouer("controles-apres-1f.js");
        assertThat(controles).doesNotContain(SECRET, "Sonatel", "Chimex", "SN-RIB", "RB1F");
        Matcher z = Pattern.compile("^(\\w+) \\(attendu 0\\) : (\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nZero = 0;
        while (z.find()) {
            assertThat(z.group(2)).as(z.group(1)).isEqualTo("0");
            nZero++;
        }
        assertThat(nZero).isEqualTo(7);
        Matcher e = Pattern.compile("^(\\w+) \\[(\\w+) (\\w+)] : (-?\\d+)$", Pattern.MULTILINE).matcher(controles);
        int nEgaux = 0;
        while (e.find()) {
            assertThat(Integer.parseInt(e.group(4))).as(e.group(1)).isEqualTo(blanc.get(e.group(2) + "." + e.group(3)));
            nEgaux++;
        }
        assertThat(nEgaux).isEqualTo(17);

        // Le contrôle des sites hors contrat voit un site retiré de la liste de son contrat
        mongoTemplate.getCollection("contrats_clients").updateOne(new Document("_id", contrat),
                new Document("$set", new Document("sites", List.of())));
        assertThat(jouer("controles-apres-1f.js")).contains("sitesHorsDeLeurContrat (attendu 0) : 1");
    }

    private String jouer(String script) throws Exception {
        MongoTestContainer.conteneur().copyFileToContainer(
                MountableFile.forHostPath("ops/mongo/" + script), "/tmp/" + script);
        String uri = "mongodb://localhost:27017/" + mongoTemplate.getDb().getName() + "?directConnection=true";
        Container.ExecResult r = MongoTestContainer.conteneur().execInContainer("mongosh", uri, "--quiet", "--file", "/tmp/" + script);
        assertThat(r.getExitCode()).as(r.getStderr()).isZero();
        Files.createDirectories(Path.of("build/rapports-1f"));
        Files.writeString(Path.of("build/rapports-1f/" + script.replace(".js", ".txt")), r.getStdout());
        return r.getStdout();
    }

    private void verifier(Map<String, Integer> blanc, String migration, List<String> comptages, List<String> motifs) {
        List<Document> r = mongoTemplate.find(new Query(Criteria.where("migrationId").regex("^" + migration + "-")),
                Document.class, RapportMigration.COLLECTION);
        assertThat(r).as("rapport " + migration).hasSize(1);
        Document c = r.get(0).get("comptages", Document.class);
        Document parMotif = r.get(0).get("parMotif", Document.class);
        List<String> ecarts = new ArrayList<>();
        if (c != null) {
            c.keySet().stream().filter(k -> !comptages.contains(k)).forEach(k -> ecarts.add(k + " : absent du rapport à blanc"));
        }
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
