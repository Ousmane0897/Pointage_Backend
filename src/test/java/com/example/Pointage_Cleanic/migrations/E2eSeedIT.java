package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.PointageCleanicApplication;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Jeu de départ des essais de bout en bout (profil {@code e2e}, ChangeUnits 9101 à 9107) : créé sur
 * une base d'essai, refusé sur toute autre base, absent hors profil.
 */
class E2eSeedIT {

    private static MongoClient client;

    @BeforeAll
    static void connecter() {
        client = MongoClients.create(MongoTestContainer.conteneur().getReplicaSetUrl());
    }

    @AfterAll
    static void fermer() {
        client.close();
    }

    private static ConfigurableApplicationContext demarrer(String base, String... extra) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.data.mongodb.uri=" + MongoTestContainer.conteneur().getReplicaSetUrl(base),
                "--server.port=0",
                "--spring.mail.host=localhost"));
        args.addAll(List.of(extra));
        return new SpringApplicationBuilder(PointageCleanicApplication.class).run(args.toArray(String[]::new));
    }

    private static String telephone(MongoDatabase db, String email) {
        return db.getCollection("comptes").find(new Document("identifiants.email", email)).first()
                .get("identifiants", Document.class).getString("telephone");
    }

    private static long executions(MongoDatabase db, String changeId) {
        return db.getCollection("mongockChangeLog")
                .countDocuments(new Document("changeId", changeId).append("state", "EXECUTED"));
    }

    @Test
    void profil_e2e_cree_comptes_articles_et_stock_initial() {
        String base = "cleanic_" + UUID.randomUUID().toString().substring(0, 8) + E2eGardeFou.SUFFIXE;
        String mdpSuperadmin = UUID.randomUUID().toString();
        String mdpStock = UUID.randomUUID().toString();
        MongoDatabase db = client.getDatabase(base);

        try (ConfigurableApplicationContext contexte = demarrer(base, "--spring.profiles.active=e2e",
                "--E2E_SUPERADMIN_PASSWORD=" + mdpSuperadmin, "--E2E_STOCK_PASSWORD=" + mdpStock)) {
            PasswordEncoder encodeur = contexte.getBean(PasswordEncoder.class);

            assertThat(executions(db, "9101-e2e-comptes")).isEqualTo(1);
            assertThat(executions(db, "9102-e2e-stock")).isEqualTo(1);

            // Depuis 1g : collection comptes et profils (DIRECTION + ADMIN pour la Directrice).
            Document directrice = db.getCollection("comptes")
                    .find(new Document("identifiants.email", E2eComptesSeed.EMAIL_DIRECTRICE)).first();
            assertThat(directrice).isNotNull();
            assertThat(directrice.getBoolean("mustChangePassword")).isFalse();
            assertThat(encodeur.matches(mdpSuperadmin, directrice.getString("motDePasseHash"))).isTrue();
            List<String> codesDirectrice = codesProfils(db, directrice);
            assertThat(codesDirectrice).containsExactlyInAnyOrder("DIRECTION", "ADMIN");

            Document stock = db.getCollection("comptes")
                    .find(new Document("identifiants.email", E2eComptesSeed.EMAIL_STOCK)).first();
            assertThat(stock.getBoolean("actif")).isTrue();
            assertThat(encodeur.matches(mdpStock, stock.getString("motDePasseHash"))).isTrue();
            Document profilStock = db.getCollection("profils").find(new Document("code", "E2E-STOCK")).first();
            List<Document> droits = profilStock.getList("droits", Document.class);
            assertThat(droits).as("aucun droit RH").noneMatch(d -> d.getString("cle").startsWith("rh."));
            assertThat(droits).anyMatch(d -> d.getString("cle").equals("stock.bonsEntree"));
            assertThat(droits).anyMatch(d -> d.getString("cle").equals("stock.inventaires")
                    && d.getString("niveau").equals("VALIDATION"));

            for (String email : List.of(E2eComptesSeed.EMAIL_LIMITE, E2eComptesSeed.EMAIL_ADMIN)) {
                assertThat(db.getCollection("comptes").countDocuments(new Document("identifiants.email", email)))
                        .isEqualTo(1);
            }
            assertThat(db.getCollection("dossiers_employes").countDocuments(new Document("email", E2eComptesSeed.EMAIL_RECRUE)))
                    .as("fiche du Personnel sans compte").isEqualTo(1);

            // 1d (9103) : migrations 0031, 0032 et 0034 rejouées sur le jeu
            assertThat(executions(db, "9103-e2e-referentiels")).isEqualTo(1);
            directrice = db.getCollection("comptes").find(new Document("identifiants.email", E2eComptesSeed.EMAIL_DIRECTRICE)).first();
            assertThat(directrice.getString("employeId")).as("Directrice rattachée par e-mail").isEqualTo(E2eReferentielsSeed.DOSSIER_DIRECTRICE);
            assertThat(directrice.getBoolean("aRelier")).isFalse();
            assertThat(employeDe(db, "ancien.compta@e2e.pointic.test")).as("par matricule").isEqualTo("e2e-f-mat");
            assertThat(employeDe(db, "fatou.ba@e2e.pointic.test")).as("par e-mail").isEqualTo("e2e-f-mail");
            assertThat(employeDe(db, "chef.equipe@e2e.pointic.test")).as("par téléphone").isEqualTo("e2e-f-tel");
            assertThat(aTraiter(db, "COMPTE")).containsExactlyInAnyOrder(
                    "AUCUNE_FICHE", "AUCUNE_FICHE", "AUCUNE_FICHE", "AUCUNE_FICHE", "CRITERES_CONTRADICTOIRES", "FICHES_MULTIPLES");
            assertThat(aTraiter(db, "DOUBLON_FICHE")).containsExactlyInAnyOrder("TELEPHONE_EN_DOUBLE", "DOUBLON_NOM_NAISSANCE");
            assertThat(aTraiter(db, "FICHE_LEGACY")).containsExactlyInAnyOrder("RAPPROCHEMENT_FAIBLE", "ORPHELIN");
            Document agent = db.getCollection("dossiers_employes").find(new Document("_id", E2eReferentielsSeed.DOSSIER_AGENT_1)).first();
            assertThat(agent.getList("idsHistoriques", String.class)).containsExactly("employes_complet:e2e-leg-1");
            assertThat(db.getCollection("terrain_alertes").countDocuments(new Document("niveauActuel", "DIRECTION_GENERALE"))).isEqualTo(1);
            assertThat(db.getCollection("comptes").countDocuments(new Document("identifiants.email", E2eReferentielsSeed.EMAIL_RH))).isEqualTo(1);
            // 1d-2 (9104) : compte RH formation relié à sa fiche, sans copie de l'identité
            assertThat(executions(db, "9104-e2e-convergence")).isEqualTo(1);
            Document rhFormation = db.getCollection("comptes")
                    .find(new Document("identifiants.email", E2eConvergenceSeed.EMAIL_RH_FORMATION)).first();
            assertThat(rhFormation).isNotNull();
            assertThat(rhFormation.getString("employeId")).isEqualTo(E2eConvergenceSeed.DOSSIER_FORMATRICE);
            assertThat(rhFormation).doesNotContainKeys("prenom", "nom", "poste");
            assertThat(db.getCollection("formations").countDocuments(new Document("typeFormateur", "INTERNE")
                    .append("formateurEmployeId", E2eConvergenceSeed.DOSSIER_FORMATRICE))).isEqualTo(1);
            assertThat(db.getCollection("sessions_formation").countDocuments(new Document("formationId", E2eConvergenceSeed.FORMATION))).isEqualTo(1);
            assertThat(db.getCollection("grilles_evaluation").countDocuments(new Document("actif", true))).isEqualTo(1);
            // Correctifs e2e 1d-2 : grille versionnée, grille de contrôle chimie du lot à contrôler
            assertThat(db.getCollection("grilles_evaluation").countDocuments(new Document("version", 0L))).isEqualTo(1);
            assertThat(db.getCollection("production_chimie_grilles_controle")
                    .countDocuments(new Document("produitNom", "Détergent essai").append("actif", true))).isEqualTo(1);
            Document agent2 = db.getCollection("dossiers_employes").find(new Document("matricule", "E2E-A02")).first();
            assertThat(agent2).isNotNull();
            assertThat(agent2.keySet()).contains("numeroIdentification", "dateNaissance", "genre", "nationalite",
                    "situationMatrimoniale", "dateEntree", "adresse", "telephone", "email", "agentId");
            assertThat(db.getCollection("bulletins_paie").countDocuments(new Document("statut", "BROUILLON"))).isEqualTo(1);
            assertThat(db.getCollection("production_chimie_lots").countDocuments(new Document("statutControle", "EN_ATTENTE_CONTROLE"))).isEqualTo(1);
            assertThat(db.getCollection("terrain_materiel").countDocuments(new Document("_id", E2eConvergenceSeed.MATERIEL))).isEqualTo(1);
            // Compte qualité relié à sa fiche, profil de saisie contrôle chimie + matériel Terrain
            Document qualite = db.getCollection("comptes")
                    .find(new Document("identifiants.email", E2eConvergenceSeed.EMAIL_QUALITE)).first();
            assertThat(qualite).isNotNull();
            assertThat(qualite.getString("employeId")).isEqualTo(E2eConvergenceSeed.DOSSIER_QUALITE);
            assertThat(qualite).doesNotContainKeys("prenom", "nom", "poste");
            Document profilQualite = db.getCollection("profils")
                    .find(new Document("code", E2eConvergenceSeed.PROFIL_QUALITE)).first();
            assertThat(profilQualite).isNotNull();
            assertThat(qualite.getList("profilIds", Object.class)).extracting(String::valueOf)
                    .containsExactly(String.valueOf(profilQualite.get("_id")));
            // 1e (9105) : articles libres, magasins de départ, cas du catalogue ouverts par les migrations
            assertThat(executions(db, "9105-e2e-articles")).isEqualTo(1);
            assertThat(db.getCollection("articles").countDocuments(new Document("_id", E2eArticlesSeed.ARTICLE_MATERIEL)
                    .append("famille", "MATERIEL"))).isEqualTo(1);
            assertThat(db.getCollection("magasins").countDocuments(new Document("code",
                    new Document("$in", List.of("MAG-CENTRAL", "MAG-ATELIER"))))).isEqualTo(2);
            assertThat(aTraiter(db, "ARTICLE_FAMILLE")).containsExactly("RECLASSEMENT_PROPOSE");
            assertThat(aTraiter(db, "ARTICLE_MATERIEL")).containsExactly("MATERIEL_A_REGROUPER", "MATERIEL_A_REGROUPER");
            assertThat(aTraiter(db, "ARTICLE_PHYTO")).containsExactly("UNITE_A_CONFIRMER");
            assertThat(db.getCollection("articles").countDocuments(new Document("code", "PHY-" + E2eArticlesSeed.HOMOLOGATION_REPRISE)
                    .append("unite", "L"))).isEqualTo(1);
            Document articles = db.getCollection("comptes")
                    .find(new Document("identifiants.email", E2eArticlesSeed.EMAIL_ARTICLES)).first();
            assertThat(articles).isNotNull();
            assertThat(articles.getString("type")).isEqualTo("EXTERNE");
            assertThat(articles.get("dateExpiration")).as("un compte EXTERNE a une date de fin").isNotNull();
            // 1f (9106) : comptes Commercial et Finances, tiers, contrat en brouillon, grille datée, cas à trancher
            assertThat(executions(db, "9106-e2e-tiers")).isEqualTo(1);
            for (String[] c : new String[][]{{E2eTiersSeed.EMAIL_COMMERCIAL, "RESPONSABLE_COMMERCIAL"},
                    {E2eTiersSeed.EMAIL_FINANCES, "RESPONSABLE_FINANCES"}}) {
                Document compte = db.getCollection("comptes").find(new Document("identifiants.email", c[0])).first();
                assertThat(compte).as(c[0]).isNotNull();
                assertThat(compte.getString("type")).isEqualTo("EXTERNE");
                assertThat(codesProfils(db, compte)).containsExactly(c[1]);
                assertThat(encodeur.matches(mdpStock, compte.getString("motDePasseHash"))).isTrue();
            }
            assertThat(db.getCollection("clients").countDocuments(new Document("_id",
                    new Document("$in", List.of(E2eTiersSeed.CLIENT_ALPHA, E2eTiersSeed.CLIENT_PROSPECT))))).isEqualTo(2);
            assertThat(db.getCollection("fournisseurs").countDocuments(new Document("_id",
                    new Document("$in", List.of(E2eTiersSeed.FOURNISSEUR_CHIMIE, E2eTiersSeed.FOURNISSEUR_MATERIEL))))).isEqualTo(2);
            Document contrat = db.getCollection("contrats_clients").find(new Document("_id", E2eTiersSeed.CONTRAT_BROUILLON)).first();
            assertThat(contrat.getString("statut")).isEqualTo("BROUILLON");
            assertThat(contrat.get("piece", Document.class).get("numero")).as("numéro attribué à la validation").isNull();
            assertThat(db.getCollection("sites_clients").find(new Document("code", E2eStockSeed.CODE_SITE)).first()
                    .getString("clientId")).as("site du Stock rattaché par la 0049 rejouée").isNotBlank();
            assertThat(db.getCollection("categories_professionnelles").find(new Document("_id", E2eTiersSeed.GRILLE)).first()
                    .getList("versions", Document.class)).hasSize(2);
            assertThat(aTraiter(db, "CLIENT_TEXTE")).containsExactly("TIERS_PROCHE");
            assertThat(aTraiter(db, "FOURNISSEUR_TEXTE")).contains("TIERS_PROCHE");
            assertThat(aTraiter(db, "GRILLE_CHAMP_PAIE")).containsExactly("CHAMP_PAIE_A_TRANCHER",
                    "CHAMP_PAIE_A_TRANCHER", "CHAMP_PAIE_A_TRANCHER");
            // 1i (9107) : fichiers d'avant 1i repris par la 0055 rejouée, deux cas à vérifier, une pièce libre
            assertThat(executions(db, "9107-e2e-fichiers")).isEqualTo(1);
            Document materiel = db.getCollection("articles").find(new Document("_id", E2eArticlesSeed.ARTICLE_MATERIEL)).first();
            assertThat(materiel.getString("photoFichierId")).isNotBlank();
            assertThat(materiel.getString("ficheTechniqueFichierId")).isNotBlank();
            assertThat(db.getCollection("documents_employes").find(new Document("_id", E2eFichiersSeed.DOCUMENT_RH)).first()
                    .getString("fichierId")).isNotBlank();
            assertThat(db.getCollection("sanctions").find(new Document("_id", E2eFichiersSeed.SANCTION)).first()
                    .getList("piecesJointes", Document.class).get(0).getString("fichierId")).isNotBlank();
            assertThat(aTraiter(db, "FICHIER_A_VERIFIER")).containsExactlyInAnyOrder("TYPE_NON_ADMIS", "TYPE_DIVERGENT");
            Document libre = db.getCollection("fichiers").find(new Document("_id", E2eFichiersSeed.PIECE_LIBRE)).first();
            assertThat(libre.getString("categorie")).isEqualTo("AUTRE");
            assertThat(libre.getString("mimeType")).isEqualTo("application/pdf");
            assertThat(db.getCollection("fichiers").countDocuments(new Document("statut", "ACTIF"))).isEqualTo(7);
            assertThat(db.getCollection("fs.files").countDocuments()).isEqualTo(7);
            // 1k (9108) : numéros de sécurité, deux comptes du second facteur, limites d'envoi relevées
            assertThat(executions(db, "9108-e2e-securite")).isEqualTo(1);
            assertThat(telephone(db, E2eComptesSeed.EMAIL_DIRECTRICE)).isEqualTo(E2eSecuriteSeed.TELEPHONE_DIRECTRICE);
            assertThat(telephone(db, E2eTiersSeed.EMAIL_FINANCES)).isEqualTo(E2eSecuriteSeed.TELEPHONE_FINANCES);
            assertThat(telephone(db, E2eSecuriteSeed.EMAIL_SECURITE)).isEqualTo(E2eSecuriteSeed.TELEPHONE_SECURITE);
            assertThat(telephone(db, E2eSecuriteSeed.EMAIL_VERROU)).isEqualTo(E2eSecuriteSeed.TELEPHONE_VERROU);
            assertThat(contexte.getEnvironment().getProperty("securite.double-authentification.active")).isEqualTo("true");
            assertThat(db.getCollection("parametres").countDocuments(new Document("cle",
                    "securite.deuxiemeFacteur.envoisParCompteParHeure").append("valeur", 50L))).isEqualTo(1);
            assertThat(db.getCollection("parametres").countDocuments(new Document("cle",
                    "securite.deuxiemeFacteur.delaiRenvoiSecondes").append("valeur", E2eSecuriteSeed.DELAI_RENVOI_SECONDES)))
                    .isEqualTo(1);
        }

        assertThat(db.getCollection("sites_clients").countDocuments(new Document("code", E2eStockSeed.CODE_SITE)))
                .isEqualTo(1);
        assertThat(db.getCollection("articles").countDocuments())
                .as("9102, plus les 4 articles de 9105 et celui que la reprise phyto crée")
                .isEqualTo(E2eStockSeed.ARTICLES.size() + 5);
        Document sortie = db.getCollection("articles").find(new Document("code", "E2E-SORTIE")).first();
        Document solde = db.getCollection("stockv2_etats_stock")
                .find(new Document("produitId", sortie.getObjectId("_id").toHexString())).first();
        assertThat(solde).as("stock initial dans l'entrepôt unique").isNotNull();
        assertThat(solde.get("siteId")).isNull();
        assertThat(solde.getDouble("quantite")).isEqualTo(50.0);
    }

    @Test
    void profil_e2e_refuse_une_base_qui_n_est_pas_une_base_d_essai() {
        // Copie de production qui contient « e2e » sans se terminer par « _e2e » : refusée (1k, 29/12).
        String base = "cleanic_prod_e2e_copie_" + Math.abs(UUID.randomUUID().getMostSignificantBits() % 100_000_000L);

        assertThatThrownBy(() -> demarrer(base, "--spring.profiles.active=e2e",
                "--E2E_SUPERADMIN_PASSWORD=x", "--E2E_STOCK_PASSWORD=y").close())
                .hasStackTraceContaining("n'est pas une base d'essai");
        assertThat(client.getDatabase(base).getCollection("comptes").countDocuments()).isZero();
        assertThat(client.getDatabase(base).getCollection("parametres").countDocuments(
                new Document("cle", new Document("$regex", "^securite\\.deuxiemeFacteur\\."))))
                .as("aucun réglage du second facteur écrit par la 9108").isZero();
    }

    @Test
    void profil_e2e_sans_mot_de_passe_refuse_de_demarrer() {
        String base = "cleanic_" + UUID.randomUUID().toString().substring(0, 8) + E2eGardeFou.SUFFIXE;

        assertThatThrownBy(() -> demarrer(base, "--spring.profiles.active=e2e",
                "--E2E_SUPERADMIN_PASSWORD=", "--E2E_STOCK_PASSWORD=").close())
                .hasStackTraceContaining("E2E_SUPERADMIN_PASSWORD");
    }

    @Test
    void hors_profil_e2e_aucun_compte_d_essai() {
        String base = "migr_" + UUID.randomUUID().toString().substring(0, 8);
        MongoDatabase db = client.getDatabase(base);

        demarrer(base).close();

        assertThat(executions(db, "9101-e2e-comptes")).isZero();
        assertThat(db.getCollection("comptes").countDocuments(
                new Document("identifiants.email", E2eComptesSeed.EMAIL_DIRECTRICE))).isZero();
        // 1k : ni la 9108, ni ses comptes, ni ses réglages du second facteur hors du profil e2e.
        assertThat(executions(db, "9108-e2e-securite")).isZero();
        assertThat(db.getCollection("comptes").countDocuments(new Document("identifiants.email",
                new Document("$in", List.of(E2eSecuriteSeed.EMAIL_SECURITE, E2eSecuriteSeed.EMAIL_VERROU))))).isZero();
        assertThat(db.getCollection("parametres").countDocuments(new Document("cle",
                new Document("$in", List.of("securite.deuxiemeFacteur.delaiRenvoiSecondes",
                        "securite.deuxiemeFacteur.envoisParCompteParHeure", "securite.deuxiemeFacteur.envoisParNumeroPar24h")))
                .append("origine", "MIGRATION"))).isZero();
    }

    private static String employeDe(MongoDatabase db, String email) {
        return db.getCollection("comptes").find(new Document("identifiants.email", email)).first().getString("employeId");
    }

    private static List<String> aTraiter(MongoDatabase db, String nature) {
        List<String> motifs = new ArrayList<>();
        db.getCollection("rapprochements").find(new Document("nature", nature).append("statut", "A_TRAITER"))
                .forEach(d -> motifs.add(d.getString("motif")));
        return motifs;
    }

    private static List<String> codesProfils(MongoDatabase db, Document compte) {
        List<String> codes = new java.util.ArrayList<>();
        for (Object id : compte.getList("profilIds", Object.class)) {
            Object cle = id instanceof String t && org.bson.types.ObjectId.isValid(t) ? new org.bson.types.ObjectId(t) : id;
            Document p = db.getCollection("profils").find(new Document("_id", cle)).first();
            if (p != null) {
                codes.add(p.getString("code"));
            }
        }
        return codes;
    }
}
