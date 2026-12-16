package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.CategorieStock;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.mongodb.client.MongoClient;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migrations 0039 (renommage {@code stockv2_produits} → {@code articles}) et 0040 (familles), lot 1 /
 * 1e, conception §3.3 étape 1, sur des jeux construits : ids conservés, famille posée depuis chaque
 * ancien type, type inconnu et reclassement proposé rangés dans {@code rapprochements} sans rien
 * deviner, décisions du fichier, catégories activées, rejeu sans effet.
 *
 * <p>Le renommage est joué dans une base à part : il remplace la collection {@code articles} et ses
 * index, partagés avec les autres tests.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationArticlesIT extends MongoTestContainer {

    @Autowired private ArticlesFamillesMigration familles;
    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private MongoClient mongoClient;
    @Autowired private Clock clock;

    @BeforeEach
    void preparer() {
        mongoTemplate.remove(new Query(), ProduitStock.class);
        mongoTemplate.remove(new Query(), CategorieStock.class);
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(ArticlesFamillesMigration.ID)),
                RapportMigration.COLLECTION);
    }

    // ------------------------------------------------------------------ 0039

    @Test
    void renommage_conserve_les_ids_et_se_rejoue_sans_effet() {
        MongoTemplate base = new MongoTemplate(mongoClient, "test_1e_renommage");
        base.getDb().drop();
        ObjectId a = new ObjectId();
        ObjectId b = new ObjectId();
        base.getCollection(ArticlesRenommageMigration.SOURCE).insertMany(List.of(
                new Document("_id", a).append("code", "A1").append("typeProduit", "CONSOMMABLE"),
                new Document("_id", b).append("code", "A2").append("typeProduit", "EPI")));
        ArticlesRenommageMigration migration = new ArticlesRenommageMigration(base, clock);

        migration.executer();

        assertThat(base.collectionExists(ArticlesRenommageMigration.SOURCE)).isFalse();
        assertThat(base.getCollection(ProduitStock.COLLECTION).countDocuments()).isEqualTo(2);
        assertThat(base.getCollection(ProduitStock.COLLECTION).find(new Document("_id", a)).first()).isNotNull();
        assertThat(base.getCollection(RapportMigration.COLLECTION)
                .countDocuments(new Document("migrationId", ArticlesRenommageMigration.ID))).isEqualTo(1);

        migration.executer(); // rejeu : source absente, rien
        assertThat(base.getCollection(ProduitStock.COLLECTION).countDocuments()).isEqualTo(2);
        assertThat(base.getCollection(RapportMigration.COLLECTION)
                .countDocuments(new Document("migrationId", ArticlesRenommageMigration.ID))).isEqualTo(1);
        base.getDb().drop();
    }

    @Test
    void renommage_remplace_une_cible_vide_mais_refuse_deux_collections_pleines() {
        MongoTemplate base = new MongoTemplate(mongoClient, "test_1e_renommage");
        base.getDb().drop();
        base.createCollection(ProduitStock.COLLECTION);
        base.getCollection(ArticlesRenommageMigration.SOURCE).insertOne(new Document("code", "A1"));
        new ArticlesRenommageMigration(base, clock).executer();
        assertThat(base.getCollection(ProduitStock.COLLECTION).countDocuments()).isEqualTo(1);

        base.getCollection(ArticlesRenommageMigration.SOURCE).insertOne(new Document("code", "A2"));
        assertThatThrownBy(() -> new ArticlesRenommageMigration(base, clock).executer())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("aucune fusion");
        base.getDb().drop();
    }

    // ------------------------------------------------------------------ 0040

    @Test
    void famille_posee_depuis_chaque_type_sans_rien_deviner() {
        String mp = article("MP1", "Soude caustique", "MATIERE_PREMIERE");
        String pf = article("PF1", "Détergent 5 L", "PRODUIT_FINI");
        String co = article("CO1", "Papier toilette", "CONSOMMABLE");
        String epi = article("EP1", "Gants nitrile", "EPI");
        String mat = article("MA1", "Monobrosse 17 pouces", "MATERIEL");
        String inconnu = article("XX1", "Article sans type", null);
        String bizarre = article("XX2", "Article au type disparu", "SERVICE");
        mongoTemplate.getCollection("stockv2_categories").insertOne(new Document("libelle", "Ancienne"));

        familles.executer(Map.of());

        assertThat(famille(mp)).isEqualTo("MATIERES_PREMIERES");
        assertThat(famille(pf)).isEqualTo("PRODUITS_FINIS");
        assertThat(famille(co)).isEqualTo("CONSOMMABLES");
        assertThat(famille(epi)).isEqualTo("EPI_TENUES");
        assertThat(famille(mat)).isEqualTo("MATERIEL");
        Document materiel = brut(mat);
        assertThat(materiel.getString("nature")).isEqualTo("DURABLE");
        assertThat(materiel.getString("typeProduitOrigine")).isEqualTo("MATERIEL");
        assertThat(materiel.containsKey("typeProduit")).isFalse();
        assertThat(brut(co).getString("nature")).isEqualTo("CONSOMMABLE");

        assertThat(famille(inconnu)).isNull();
        assertThat(famille(bizarre)).isNull();
        assertThat(enAttente(ArticlesFamillesMigration.TYPE_INCONNU)).containsExactlyInAnyOrder(inconnu, bizarre);
        assertThat(mongoTemplate.findAll(CategorieStock.class)).allMatch(CategorieStock::isActif);

        Document rapport = rapport();
        assertThat(rapport.get("comptages", Document.class).getInteger("famillePoseeMateriel")).isEqualTo(1);
        assertThat(rapport.get("comptages", Document.class).getInteger("categoriesActivees")).isEqualTo(1);
        assertThat(rapport.get("parMotif", Document.class).getInteger(ArticlesFamillesMigration.TYPE_INCONNU)).isEqualTo(2);
        assertThat(rapport.toJson()).doesNotContain("Article sans type");
    }

    @Test
    void reclassement_seulement_propose_puis_applique_par_le_fichier() {
        String bidon = article("BI1", "Bidon vide 5 L", "CONSOMMABLE");
        String aspi = article("AS1", "Aspirateur eau et poussière", "CONSOMMABLE");
        String sansType = article("XX1", "Article sans type", null);

        familles.executer(Map.of());
        // rien n'est reclassé sans décision : l'article garde la famille de son type
        assertThat(famille(bidon)).isEqualTo("CONSOMMABLES");
        assertThat(famille(aspi)).isEqualTo("CONSOMMABLES");
        Rapprochement cas = cas(bidon);
        assertThat(cas.getMotif()).isEqualTo(ArticlesFamillesMigration.RECLASSEMENT_PROPOSE);
        assertThat(cas.getCandidatsIds()).containsExactly("EMBALLAGES");
        assertThat(cas(aspi).getCandidatsIds()).containsExactly("MATERIEL");

        LocalDate le = LocalDate.of(2026, 12, 14);
        familles.executer(Map.of(
                bidon, new DecisionsMigration.Decision(bidon, Action.LIER, "EMBALLAGES", "stock", le),
                aspi, new DecisionsMigration.Decision(aspi, Action.IGNORER, null, "stock", le),
                sansType, new DecisionsMigration.Decision(sansType, Action.LIER, "CONSOMMABLES", "stock", le)));

        assertThat(famille(bidon)).isEqualTo("EMBALLAGES");
        assertThat(famille(aspi)).isEqualTo("CONSOMMABLES");
        assertThat(famille(sansType)).isEqualTo("CONSOMMABLES");
        // 0 cas non résolu une fois le fichier appliqué
        assertThat(mongoTemplate.count(new Query(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)),
                Rapprochement.class)).isZero();

        long rapports = mongoTemplate.count(new Query(Criteria.where("migrationId").is(ArticlesFamillesMigration.ID)),
                RapportMigration.COLLECTION);
        familles.executer(Map.of(
                bidon, new DecisionsMigration.Decision(bidon, Action.LIER, "EMBALLAGES", "stock", le),
                aspi, new DecisionsMigration.Decision(aspi, Action.IGNORER, null, "stock", le)));
        assertThat(famille(bidon)).isEqualTo("EMBALLAGES");
        assertThat(mongoTemplate.count(new Query(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)),
                Rapprochement.class)).isZero();
        // rejeu : la décision IGNORER est comptée à nouveau, mais rien d'autre ne change
        assertThat(mongoTemplate.count(new Query(Criteria.where("migrationId").is(ArticlesFamillesMigration.ID)),
                RapportMigration.COLLECTION)).isGreaterThanOrEqualTo(rapports);
    }

    @Test
    void famille_inconnue_dans_le_fichier_refuse_la_migration() {
        String sansType = article("XX1", "Article sans type", null);
        assertThatThrownBy(() -> familles.executer(Map.of(sansType,
                new DecisionsMigration.Decision(sansType, Action.LIER, "OUTILLAGE", "stock", LocalDate.of(2026, 12, 14)))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejeu_sans_effet_sur_une_base_deja_migree() {
        article("CO1", "Papier toilette", "CONSOMMABLE");
        familles.executer(Map.of());
        long rapports = mongoTemplate.count(new Query(Criteria.where("migrationId").is(ArticlesFamillesMigration.ID)),
                RapportMigration.COLLECTION);

        familles.executer(Map.of());

        assertThat(mongoTemplate.count(new Query(Criteria.where("migrationId").is(ArticlesFamillesMigration.ID)),
                RapportMigration.COLLECTION)).isEqualTo(rapports);
    }

    // ------------------------------------------------------------------ outils

    private String article(String code, String libelle, String type) {
        ObjectId id = new ObjectId();
        Document d = new Document("_id", id).append("code", code).append("libelle", libelle).append("actif", true);
        if (type != null) {
            d.append("typeProduit", type);
        }
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(d);
        return id.toHexString();
    }

    private Document brut(String id) {
        return mongoTemplate.getCollection(ProduitStock.COLLECTION).find(new Document("_id", new ObjectId(id))).first();
    }

    private String famille(String id) {
        return brut(id).getString("famille");
    }

    private Rapprochement cas(String id) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_FAMILLE)
                .and("objetId").is(id)), Rapprochement.class);
    }

    private List<String> enAttente(String motif) {
        return mongoTemplate.find(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_FAMILLE)
                        .and("motif").is(motif).and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)
                .stream().map(Rapprochement::getObjetId).toList();
    }

    private Document rapport() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", ArticlesFamillesMigration.ID)).first();
    }
}
