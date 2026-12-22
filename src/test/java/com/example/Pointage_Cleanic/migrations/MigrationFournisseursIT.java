package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementTiersRequest;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import com.example.Pointage_Cleanic.services.tiers.RapprochementTiersService;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration 0050 (reprise des fournisseurs, lot 1 / 1f) sur des jeux construits : une fiche par
 * valeur normalisée, identifiants posés, instantanés gardés, renommage {@code fournisseur} →
 * {@code fournisseurOrigine} des matières premières et des produits phyto, fournisseur divergent,
 * fiches proches tranchées à l'écran, rejeu sans effet ; et les migrations 0043 / 0044 rejouées
 * après la 0050 (décision prise après coup) gardent l'ancien fournisseur.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationFournisseursIT extends MongoTestContainer {

    private static final LocalDate LE = LocalDate.of(2026, 12, 18);
    private static final String BONS = "stockv2_bons_entree";
    private static final String RECEPTIONS = "production_chimie_mouvements_stock";
    private static final String MP = MatieresPremieresArticlesMigration.COLLECTION;
    private static final String PHYTO = PhytoArticlesMigration.COLLECTION;

    @Autowired private FournisseursRepriseMigration migration;
    @Autowired private MatieresPremieresArticlesMigration matieres;
    @Autowired private PhytoArticlesMigration phyto;
    @Autowired private RapprochementTiersService rapprochements;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    void connecter() {
        AuthentificationTest.connecterSuperAdmin(mongoTemplate);
    }

    @AfterEach
    void deconnecter() {
        AuthentificationTest.deconnecter();
    }

    @BeforeEach
    @AfterEach
    void nettoyer() {
        for (String c : List.of(Fournisseur.COLLECTION, BONS, RECEPTIONS, MP, PHYTO, ProduitStock.COLLECTION)) {
            mongoTemplate.getCollection(c).deleteMany(new Document());
        }
        mongoTemplate.getCollection(CodesTiers.COLLECTION).deleteMany(new Document("_id", CodesTiers.FOURNISSEUR));
        mongoTemplate.remove(new Query(Criteria.where("objetType").in("Rapprochement", "FOURNISSEUR", "BonEntree",
                "ARTICLE", "MouvementStockChimie")), EntreeAudit.class);
        mongoTemplate.remove(new Query(Criteria.where("nature").in(NatureRapprochement.FOURNISSEUR_TEXTE,
                NatureRapprochement.ARTICLE_MP, NatureRapprochement.ARTICLE_PHYTO)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(FournisseursRepriseMigration.ID,
                MatieresPremieresArticlesMigration.ID, PhytoArticlesMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void une_fiche_par_valeur_normalisee_identifiants_poses_et_rejeu_sans_effet() {
        String b1 = document(BONS, "fournisseur", "SENCHIM");
        String b2 = document(BONS, "fournisseur", "Senchim");
        String b3 = document(BONS, "fournisseur", " senchim ");
        String sansTexte = document(BONS, "fournisseur", "  ");
        String article = article("SOU-01", "Soude", "Sénchim");
        String reception = document(RECEPTIONS, "fournisseur", "Chimex");
        String dejaRelie = new ObjectId().toHexString();
        mongoTemplate.getCollection(BONS).insertOne(new Document("_id", new ObjectId(dejaRelie))
                .append("fournisseur", "Autre texte").append("fournisseurId", "fiche-existante"));

        migration.executer(Map.of());

        assertThat(fiches()).hasSize(2);
        Fournisseur senchim = fiche("senchim");
        assertThat(senchim.getCode()).isEqualTo("FRS-0002");
        assertThat(senchim.getRaisonSociale()).as("occurrence la plus fréquente, à égalité la première").isEqualTo("SENCHIM");
        assertThat(senchim.getValeursReprises()).contains("SENCHIM", "Senchim", "Sénchim");
        assertThat(senchim.isActif()).isTrue();
        Fournisseur chimex = fiche("chimex");
        assertThat(chimex.getCode()).isEqualTo("FRS-0001");

        for (String b : List.of(b1, b2, b3)) {
            assertThat(lire(BONS, b).getString("fournisseurId")).isEqualTo(senchim.getId());
        }
        assertThat(lire(BONS, b2).getString("fournisseur")).as("instantané gardé").isEqualTo("Senchim");
        assertThat(lire(BONS, sansTexte)).doesNotContainKey("fournisseurId");
        assertThat(lire(BONS, dejaRelie).getString("fournisseurId")).isEqualTo("fiche-existante");
        Document a = lire(ProduitStock.COLLECTION, article);
        assertThat(a.getString("fournisseurPrincipalId")).isEqualTo(senchim.getId());
        assertThat(a.getString("fournisseurPrincipal")).as("champ vivant : raison sociale de la fiche").isEqualTo("SENCHIM");
        assertThat(lire(RECEPTIONS, reception).getString("fournisseurId")).isEqualTo(chimex.getId());

        Document r = rapport();
        Document comptages = r.get("comptages", Document.class);
        assertThat(comptages.getInteger("fichesCreees")).isEqualTo(2);
        assertThat(comptages.getInteger("rattachesBonsEntree")).isEqualTo(3);
        assertThat(r.toJson()).as("aucun nom dans le rapport").doesNotContainIgnoringCase("senchim").doesNotContainIgnoringCase("chimex");

        long rapports = nombreRapports();
        migration.executer(Map.of());
        assertThat(fiches()).as("rejeu : aucune fiche de plus").hasSize(2);
        assertThat(nombreRapports()).as("rejeu sans effet : pas de rapport").isEqualTo(rapports);
        assertThat(lire(BONS, b1).getString("fournisseurId")).isEqualTo(senchim.getId());
    }

    /** Point 1 du 18/12 : renommage sans écraser un fournisseurOrigine déjà présent, rejouable. */
    @Test
    void renomme_fournisseur_en_fournisseurOrigine_sans_ecraser_l_existant_et_rejouable() {
        String mpSimple = extension(MP, null, "Chimex", null);
        String mpDejaOrigine = extension(MP, null, "Nouveau texte", "Origine 1e");
        String mpVide = extension(MP, null, "", null);
        String phytoSimple = extension(PHYTO, null, "Agrosen", null);
        String phytoDejaOrigine = extension(PHYTO, null, "Autre", "Origine phyto");

        migration.executer(Map.of());

        Document m1 = lire(MP, mpSimple);
        assertThat(m1).doesNotContainKey("fournisseur");
        assertThat(m1.getString("fournisseurOrigine")).isEqualTo("Chimex");
        Document m2 = lire(MP, mpDejaOrigine);
        assertThat(m2).doesNotContainKey("fournisseur");
        assertThat(m2.getString("fournisseurOrigine")).as("jamais écrasé").isEqualTo("Origine 1e");
        assertThat(m2.getString("fournisseurNonRepris")).as("ni perdu").isEqualTo("Nouveau texte");
        assertThat(lire(MP, mpVide)).doesNotContainKey("fournisseur").doesNotContainKey("fournisseurOrigine");
        Document p1 = lire(PHYTO, phytoSimple);
        assertThat(p1).doesNotContainKey("fournisseur");
        assertThat(p1.getString("fournisseurOrigine")).isEqualTo("Agrosen");
        assertThat(lire(PHYTO, phytoDejaOrigine).getString("fournisseurOrigine")).isEqualTo("Origine phyto");
        assertThat(fiche("chimex")).as("le texte des extensions nourrit les fiches").isNotNull();
        assertThat(fiche("agrosen")).isNotNull();

        Document comptages = rapport().get("comptages", Document.class);
        assertThat(comptages.getInteger("fournisseurRenommeMatieresPremieres")).isEqualTo(1);
        assertThat(comptages.getInteger("origineDejaPresenteMatieresPremieres")).isEqualTo(1);
        assertThat(comptages.getInteger("fournisseurRenommePhyto")).isEqualTo(1);
        assertThat(comptages.getInteger("origineDejaPresentePhyto")).isEqualTo(1);

        long rapports = nombreRapports();
        int nbFiches = fiches().size();
        migration.executer(Map.of());
        assertThat(lire(MP, mpSimple).getString("fournisseurOrigine")).isEqualTo("Chimex");
        assertThat(lire(MP, mpDejaOrigine).getString("fournisseurOrigine")).isEqualTo("Origine 1e");
        assertThat(lire(PHYTO, phytoSimple).getString("fournisseurOrigine")).isEqualTo("Agrosen");
        assertThat(fiches()).hasSize(nbFiches);
        assertThat(nombreRapports()).as("rejeu sans effet").isEqualTo(rapports);
    }

    /** Point 2 du 18/12 : 0043 et 0044 rejouées après une décision lisent fournisseurOrigine. */
    @Test
    void decision_prise_apres_0050_l_ancien_fournisseur_est_conserve() {
        // matière première ambiguë (deux articles « Tensioactif ») : en attente après la 0043
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertMany(List.of(
                articleDoc("TEN-A", "Tensioactif", "MATIERES_PREMIERES", "KG"),
                articleDoc("TEN-B", "Tensioactif", "MATIERES_PREMIERES", "KG"),
                articleDoc("FON-A", "Fongicide", "CONSOMMABLES", "L"),
                articleDoc("FON-B", "Fongicide", "CONSOMMABLES", "L")));
        ObjectId mp = new ObjectId();
        mongoTemplate.getCollection(MP).insertOne(new Document("_id", mp).append("code", "").append("nom", "Tensioactif")
                .append("unite", "KG").append("quantiteEnStock", 5.0).append("seuilCritique", 1.0).append("actif", true)
                .append("fournisseur", "Chimex SA"));
        ObjectId ph = new ObjectId();
        mongoTemplate.getCollection(PHYTO).insertOne(new Document("_id", ph).append("nomCommercial", "Fongicide")
                .append("numeroHomologation", "H-9").append("actif", true).append("fournisseur", "Agrosen"));
        matieres.executer(Map.of());
        phyto.executer(Map.of());
        assertThat(lire(MP, mp.toHexString())).doesNotContainKey("articleId");
        assertThat(lire(PHYTO, ph.toHexString())).doesNotContainKey("articleId");

        migration.executer(Map.of());
        assertThat(lire(MP, mp.toHexString())).doesNotContainKey("fournisseur");
        Fournisseur chimex = fiche("chimex sa");
        Fournisseur agrosen = fiche("agrosen");

        // décisions prises après la 0050 : création d'un article, migrations rejouées
        matieres.executer(Map.of(mp.toHexString(),
                new DecisionsMigration.Decision(mp.toHexString(), DecisionsMigration.Action.CREER, null, "chimie", LE)));
        phyto.executer(Map.of(ph.toHexString(),
                new DecisionsMigration.Decision(ph.toHexString(), DecisionsMigration.Action.CREER, null, "terrain", LE)));

        Document articleMp = lire(ProduitStock.COLLECTION, lire(MP, mp.toHexString()).getString("articleId"));
        assertThat(articleMp.getString("fournisseurPrincipalId")).isEqualTo(chimex.getId());
        assertThat(articleMp.getString("fournisseurPrincipal")).isEqualTo("Chimex SA");
        Document articlePhyto = lire(ProduitStock.COLLECTION, lire(PHYTO, ph.toHexString()).getString("articleId"));
        assertThat(articlePhyto.getString("fournisseurPrincipalId")).isEqualTo(agrosen.getId());
        assertThat(articlePhyto.getString("fournisseurPrincipal")).isEqualTo("Agrosen");

        // sans fiche (0050 pas encore passée) : le texte est gardé, la 0050 le reprendra
        ObjectId mp2 = new ObjectId();
        mongoTemplate.getCollection(MP).insertOne(new Document("_id", mp2).append("code", "EAU-1").append("nom", "Eau")
                .append("unite", "L").append("quantiteEnStock", 1.0).append("seuilCritique", 1.0).append("actif", true)
                .append("fournisseurOrigine", "Sodeau"));
        matieres.executer(Map.of());
        Document articleEau = lire(ProduitStock.COLLECTION, lire(MP, mp2.toHexString()).getString("articleId"));
        assertThat(articleEau.getString("fournisseurPrincipal")).isEqualTo("Sodeau");
        assertThat(articleEau).doesNotContainKey("fournisseurPrincipalId");
        migration.executer(Map.of());
        assertThat(lire(ProduitStock.COLLECTION, articleEau.getObjectId("_id").toHexString())
                .getString("fournisseurPrincipalId")).isEqualTo(fiche("sodeau").getId());
    }

    @Test
    void fournisseur_divergent_l_article_garde_le_sien_puis_decision_a_l_ecran() {
        String sansFournisseur = article("A-1", "Soude", null);
        String avecFournisseur = article("A-2", "Acide", "Senchim");
        String identique = article("A-3", "Parfum", "Chimex");
        extension(MP, sansFournisseur, "Chimex", null);
        extension(MP, avecFournisseur, "Chimex", null);
        extension(PHYTO, identique, "CHIMEX", null);

        migration.executer(Map.of());

        Fournisseur chimex = fiche("chimex");
        assertThat(lire(ProduitStock.COLLECTION, sansFournisseur).getString("fournisseurPrincipalId"))
                .as("article sans fournisseur : celui de l'extension").isEqualTo(chimex.getId());
        Document divergent = lire(ProduitStock.COLLECTION, avecFournisseur);
        assertThat(divergent.getString("fournisseurPrincipalId")).as("l'article fait foi").isEqualTo(fiche("senchim").getId());
        Rapprochement cas = cas(avecFournisseur);
        assertThat(cas.getMotif()).isEqualTo(FournisseursRepriseMigration.FOURNISSEUR_DIVERGENT);
        assertThat(cas.getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);
        assertThat(cas(identique)).as("même nom normalisé : pas de cas").isNull();

        var dto = rapprochements.decider(NatureRapprochement.FOURNISSEUR_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(DecisionRapprochementTiersRequest.Action.LIER, chimex.getId(),
                        "Fournisseur réel : Chimex", null));
        assertThat(dto.statut()).isEqualTo(StatutRapprochement.TRAITE);
        Document apres = lire(ProduitStock.COLLECTION, avecFournisseur);
        assertThat(apres.getString("fournisseurPrincipalId")).isEqualTo(chimex.getId());
        assertThat(apres.getString("fournisseurPrincipal")).isEqualTo("Chimex");
        migration.executer(Map.of());
        assertThat(cas(avecFournisseur).getStatut()).as("jamais rouvert").isEqualTo(StatutRapprochement.TRAITE);
    }

    @Test
    void fiches_proches_lier_fusionne_distincts_ne_change_rien() {
        String b1 = document(BONS, "fournisseur", "Chimex");
        document(BONS, "fournisseur", "Chimex");
        String b3 = document(BONS, "fournisseur", "Chimex Afrique");
        String b4 = document(BONS, "fournisseur", "Senchim");
        document(BONS, "fournisseur", "Senchim");
        String b6 = document(BONS, "fournisseur", "Senchin");

        migration.executer(Map.of());

        Fournisseur chimex = fiche("chimex");
        Fournisseur afrique = fiche("chimex afrique");
        Fournisseur senchim = fiche("senchim");
        Fournisseur senchin = fiche("senchin");
        Rapprochement procheAfrique = cas(afrique.getId());
        assertThat(procheAfrique.getMotif()).isEqualTo(RepriseTiers.TIERS_PROCHE);
        assertThat(procheAfrique.getCandidatsIds()).as("la plus fréquente en candidate").containsExactly(chimex.getId());
        assertThat(cas(senchin.getId()).getCandidatsIds()).containsExactly(senchim.getId());
        assertThat(cas(chimex.getId())).isNull();
        assertThat(lire(BONS, b3).getString("fournisseurId")).as("non bloquant : déjà rattaché").isEqualTo(afrique.getId());

        rapprochements.decider(NatureRapprochement.FOURNISSEUR_TEXTE, procheAfrique.getId(),
                new DecisionRapprochementTiersRequest(DecisionRapprochementTiersRequest.Action.LIER, chimex.getId(),
                        "Même société, deux libellés", null));
        assertThat(lire(BONS, b3).getString("fournisseurId")).isEqualTo(chimex.getId());
        assertThat(lire(BONS, b3).getString("fournisseur")).as("instantané gardé").isEqualTo("Chimex Afrique");
        Fournisseur fusionnee = mongoTemplate.findById(afrique.getId(), Fournisseur.class);
        assertThat(fusionnee.isActif()).isFalse();
        assertThat(fusionnee.getFusionneeDans()).isEqualTo(chimex.getId());
        assertThat(fusionnee.getMotifDesactivation()).startsWith("Fusionnée dans " + chimex.getCode());

        // journal d'audit complet : le cas, la fiche fusionnée, le document rattaché à la fiche gardée
        assertThat(audit("Rapprochement", procheAfrique.getId()).getAction()).isEqualTo(ActionAudit.MODIFICATION);
        EntreeAudit fiche = audit("FOURNISSEUR", afrique.getId());
        assertThat(fiche.getAction()).isEqualTo(ActionAudit.DESACTIVATION);
        assertThat(fiche.getNumero()).isEqualTo(afrique.getCode());
        assertThat(fiche.getMotif()).contains(procheAfrique.getId()).contains("Même société, deux libellés");
        assertThat(fiche.getChangements()).extracting(EntreeAudit.Changement::getChamp)
                .contains("actif", "fusionneeDans", "motifDesactivation");
        EntreeAudit bon = audit("BonEntree", b3);
        assertThat(bon.getAction()).isEqualTo(ActionAudit.MODIFICATION);
        assertThat(bon.getChangements()).extracting(EntreeAudit.Changement::getChamp).containsExactly("fournisseurId");
        assertThat(bon.getChangements().get(0).getApres()).isEqualTo(chimex.getId());
        assertThat(bon.getCompteId()).as("auteur de la décision").isNotNull();
        assertThat(mongoTemplate.count(new Query(Criteria.where("objetType").is("BonEntree")
                .and("objetId").in(b1, b4, b6)), EntreeAudit.class)).as("documents non touchés : aucune ligne").isZero();

        rapprochements.decider(NatureRapprochement.FOURNISSEUR_TEXTE, cas(senchin.getId()).getId(),
                new DecisionRapprochementTiersRequest(DecisionRapprochementTiersRequest.Action.DISTINCTS, null,
                        "Deux sociétés distinctes", null));
        assertThat(mongoTemplate.findById(senchin.getId(), Fournisseur.class).isActif()).isTrue();
        assertThat(lire(BONS, b6).getString("fournisseurId")).isEqualTo(senchin.getId());
        assertThat(lire(BONS, b4).getString("fournisseurId")).isEqualTo(senchim.getId());

        // un nouveau document au texte de la fiche fusionnée va à la fiche gardée
        String b7 = document(BONS, "fournisseur", "CHIMEX AFRIQUE");
        migration.executer(Map.of());
        assertThat(lire(BONS, b7).getString("fournisseurId")).isEqualTo(chimex.getId());
        assertThat(lire(BONS, b1).getString("fournisseurId")).isEqualTo(chimex.getId());
        assertThat(mongoTemplate.count(new Query(Criteria.where("nature").is(NatureRapprochement.FOURNISSEUR_TEXTE)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)).isZero();
    }

    // ------------------------------------------------------------------ outils

    private EntreeAudit audit(String type, String objetId) {
        List<EntreeAudit> l = mongoTemplate.find(new Query(Criteria.where("objetType").is(type).and("objetId").is(objetId)),
                EntreeAudit.class);
        assertThat(l).as("une ligne d'audit pour " + type + " " + objetId).hasSize(1);
        return l.get(0);
    }

    private String document(String collection, String champ, String valeur) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(collection).insertOne(new Document("_id", id).append(champ, valeur));
        return id.toHexString();
    }

    private String article(String code, String libelle, String fournisseur) {
        Document a = articleDoc(code, libelle, "MATIERES_PREMIERES", "KG");
        if (fournisseur != null) {
            a.append("fournisseurPrincipal", fournisseur);
        }
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(a);
        return a.getObjectId("_id").toHexString();
    }

    private static Document articleDoc(String code, String libelle, String famille, String unite) {
        return new Document("_id", new ObjectId()).append("code", code).append("libelle", libelle)
                .append("famille", famille).append("unite", unite).append("actif", true).append("version", 0L);
    }

    private String extension(String collection, String articleId, String fournisseur, String origine) {
        ObjectId id = new ObjectId();
        Document d = new Document("_id", id).append("actif", true).append("fournisseur", fournisseur);
        if (articleId != null) {
            d.append("articleId", articleId);
        }
        if (origine != null) {
            d.append("fournisseurOrigine", origine);
        }
        mongoTemplate.getCollection(collection).insertOne(d);
        return id.toHexString();
    }

    private Document lire(String collection, String id) {
        return mongoTemplate.getCollection(collection).find(new Document("_id", new ObjectId(id))).first();
    }

    private List<Fournisseur> fiches() {
        return mongoTemplate.findAll(Fournisseur.class);
    }

    private Fournisseur fiche(String normalisee) {
        return mongoTemplate.findOne(new Query(Criteria.where("raisonSocialeNormalisee").is(normalisee)), Fournisseur.class);
    }

    private Rapprochement cas(String objetId) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.FOURNISSEUR_TEXTE)
                .and("objetId").is(objetId)), Rapprochement.class);
    }

    private Document rapport() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", FournisseursRepriseMigration.ID)).first();
    }

    private long nombreRapports() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .countDocuments(new Document("migrationId", FournisseursRepriseMigration.ID));
    }
}
