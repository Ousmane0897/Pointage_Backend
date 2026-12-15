package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migrations 0041 (ancien catalogue {@code produits} rapproché des articles) et 0042 (archivage),
 * lot 1 / 1e, sur des jeux construits : lien par code puis par libellé avec un seul candidat,
 * orphelin et ambigu rangés dans {@code rapprochements}, décisions du fichier (article inactif créé),
 * archivage puis rejeu sur l'archive, rapport sans donnée de l'ancien produit.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationArticlesLegacyIT extends MongoTestContainer {

    private static final LocalDate LE = LocalDate.of(2026, 12, 14);

    @Autowired private ArticlesLegacyMigration legacy;
    @Autowired private ArchivageProduitsLegacyMigration archivage;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(), ProduitStock.class);
        mongoTemplate.dropCollection(ArticlesLegacyMigration.SOURCE);
        mongoTemplate.dropCollection(ArticlesLegacyMigration.ARCHIVE);
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_LEGACY)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(ArticlesLegacyMigration.ID,
                ArchivageProduitsLegacyMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void lien_par_code_puis_par_libelle_sans_rien_deviner() {
        String javel = article("JAV-01", "Eau de Javel 1 L");
        String gants = article("GANTS", "Gants de ménage");
        article("SAC-A", "Sac poubelle");
        article("SAC-B", "Sac poubelle");

        String parCode = legacyProduit("jav 01", "Javel concentrée", "litre");
        String parLibelle = legacyProduit(null, "GANTS DE MENAGE", "pièce");
        String ambigu = legacyProduit("", "Sac poubelle", "pièce");
        String orphelin = legacyProduit("XX-9", "Produit disparu", "pièce");

        legacy.executer(Map.of());

        assertThat(historiques(javel)).containsExactly("produits:" + parCode);
        assertThat(historiques(gants)).containsExactly("produits:" + parLibelle);
        assertThat(cas(ambigu).getMotif()).isEqualTo(ArticlesLegacyMigration.AMBIGU);
        assertThat(cas(ambigu).getCandidatsIds()).hasSize(2);
        assertThat(cas(orphelin).getMotif()).isEqualTo(ArticlesLegacyMigration.ORPHELIN);
        assertThat(mongoTemplate.count(new Query(), ProduitStock.class)).as("aucun article créé sans décision").isEqualTo(4);

        Document r = rapport();
        assertThat(r.get("comptages", Document.class).getInteger("liesParCode")).isEqualTo(1);
        assertThat(r.get("comptages", Document.class).getInteger("liesParLibelle")).isEqualTo(1);
        assertThat(r.toJson()).doesNotContain("Produit disparu", "Sac poubelle");

        long rapports = nbRapports();
        legacy.executer(Map.of());
        assertThat(historiques(javel)).as("rejeu sans doublon").hasSize(1);
        assertThat(nbRapports()).as("seuls les cas encore ouverts sont recomptés").isEqualTo(rapports + 1);
    }

    @Test
    void decisions_du_fichier_puis_archivage_et_rejeu_sur_l_archive() {
        String sac = article("SAC-A", "Sac poubelle");
        article("SAC-B", "Sac poubelle");
        String ambigu = legacyProduit("", "Sac poubelle", "pièce");
        String orphelin = legacyProduit("XX-9", "Produit disparu", "kg");
        String mort = legacyProduit("OLD", "Produit mort", "pièce");

        legacy.executer(Map.of());
        archivage.executer();
        assertThat(mongoTemplate.collectionExists(ArticlesLegacyMigration.SOURCE)).isFalse();
        assertThat(mongoTemplate.getCollection(ArticlesLegacyMigration.ARCHIVE).countDocuments()).isEqualTo(3);
        archivage.executer(); // rejeu : rien
        assertThat(mongoTemplate.count(new Query(Criteria.where("migrationId").is(ArchivageProduitsLegacyMigration.ID)),
                RapportMigration.COLLECTION)).isEqualTo(1);

        legacy.executer(Map.of(
                ambigu, new DecisionsMigration.Decision(ambigu, Action.LIER, sac, "stock", LE),
                orphelin, new DecisionsMigration.Decision(orphelin, Action.CREER, null, "stock", LE),
                mort, new DecisionsMigration.Decision(mort, Action.IGNORER, null, "stock", LE)));

        assertThat(historiques(sac)).containsExactly("produits:" + ambigu);
        ProduitStock cree = mongoTemplate.findOne(new Query(Criteria.where("idsHistoriques").is("produits:" + orphelin)),
                ProduitStock.class);
        assertThat(cree).isNotNull();
        assertThat(cree.isActif()).as("créé inactif, à compléter").isFalse();
        assertThat(cree.getCode()).isEqualTo("XX-9");
        assertThat(cree.getFamille()).isEqualTo("CONSOMMABLES");
        assertThat(cree.getUnite()).isEqualTo(UniteStock.KG);
        assertThat(mongoTemplate.count(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_LEGACY)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)).isZero();

        long rapports = nbRapports();
        legacy.executer(Map.of(mort, new DecisionsMigration.Decision(mort, Action.IGNORER, null, "stock", LE)));
        assertThat(mongoTemplate.count(new Query(), ProduitStock.class)).as("rejeu : aucun second article").isEqualTo(3);
        assertThat(nbRapports()).isEqualTo(rapports);
    }

    @Test
    void unite_libre_ramenee_a_l_unite_du_stock() {
        assertThat(ArticlesLegacyMigration.unite("Litres")).isEqualTo(UniteStock.L);
        assertThat(ArticlesLegacyMigration.unite("pièce")).isEqualTo(UniteStock.PIECE);
        assertThat(ArticlesLegacyMigration.unite("carton de 12")).isNull();
        assertThat(ArticlesLegacyMigration.unite(null)).isNull();
    }

    @Test
    void sans_ancien_catalogue_rien_a_faire() {
        legacy.executer(Map.of());
        archivage.executer();
        assertThat(nbRapports()).isZero();
        assertThat(mongoTemplate.collectionExists(ArticlesLegacyMigration.ARCHIVE)).isFalse();
    }

    // ------------------------------------------------------------------ outils

    private String article(String code, String libelle) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("libelle", libelle).append("famille", "CONSOMMABLES").append("actif", true));
        return id.toHexString();
    }

    private String legacyProduit(String code, String nom, String unite) {
        ObjectId id = new ObjectId();
        Document d = new Document("_id", id).append("nomProduit", nom).append("uniteDeMesure", unite);
        if (code != null) {
            d.append("codeProduit", code);
        }
        mongoTemplate.getCollection(ArticlesLegacyMigration.SOURCE).insertOne(d);
        return id.toHexString();
    }

    private List<String> historiques(String articleId) {
        Document d = mongoTemplate.getCollection(ProduitStock.COLLECTION).find(new Document("_id", new ObjectId(articleId))).first();
        List<String> l = d.getList("idsHistoriques", String.class);
        return l == null ? List.of() : l;
    }

    private Rapprochement cas(String id) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_LEGACY)
                .and("objetId").is(id)), Rapprochement.class);
    }

    private Document rapport() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", ArticlesLegacyMigration.ID)).first();
    }

    private long nbRapports() {
        return mongoTemplate.count(new Query(Criteria.where("migrationId").is(ArticlesLegacyMigration.ID)),
                RapportMigration.COLLECTION);
    }
}
