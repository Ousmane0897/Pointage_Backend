package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.productionchimie.MatierePremiereService;
import com.mongodb.client.model.IndexOptions;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.example.Pointage_Cleanic.migrations.MatieresPremieresArticlesMigration.COLLECTION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migration 0043 (matières premières rattachées aux articles, lot 1 / 1e) sur des jeux construits :
 * lien par code puis par libellé, création, cas en attente (unité divergente, conflit, ambigu),
 * décisions, rejeu, solde chimie inchangé, index {@code code_unique} supprimé avant.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationMatieresPremieresArticlesIT extends MongoTestContainer {

    private static final LocalDate LE = LocalDate.of(2026, 12, 15);

    @Autowired private MatieresPremieresArticlesMigration migration;
    @Autowired private MatierePremiereService matieres;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(), ProduitStock.class);
        mongoTemplate.getCollection(COLLECTION).deleteMany(new Document());
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_MP)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(MatieresPremieresArticlesMigration.ID)),
                RapportMigration.COLLECTION);
    }

    @Test
    void lien_creation_et_cas_en_attente_sans_toucher_au_solde() {
        String soude = article("SOU-01", "Soude caustique", "MATIERES_PREMIERES", "KG");
        String parfum = article("PAR-9", "Parfum citron", "MATIERES_PREMIERES", "L");
        String acide = article("ACI-01", "Acide citrique", "MATIERES_PREMIERES", "KG");
        String gants = article("GAN-01", "Gants nitrile", "EPI_TENUES", "PIECE");
        article("TEN-A", "Tensioactif", "MATIERES_PREMIERES", "KG");
        article("TEN-B", "Tensioactif", "MATIERES_PREMIERES", "KG");

        String parCode = mp("sou 01", "Soude", "KG", 12.5, true);
        String parLibelle = mp("X-1", "PARFUM CITRON", "L", 3.0, true);
        String divergente = mp("ACI-01", "Acide citrique", "L", 7.0, true);
        String conflit = mp("GAN-01", "Gants nitrile", "PIECE", 1.0, true);
        String ambigu = mp("", "Tensioactif", "KG", 20.0, true);
        String nouvelle = mp("EAU-01", "Eau déminéralisée", "L", 100.0, false);
        double soldeAvant = soldeChimie();

        migration.preparer();
        migration.executer(Map.of());

        assertThat(articleDe(parCode)).isEqualTo(soude);
        assertThat(articleDe(parLibelle)).isEqualTo(parfum);
        assertThat(cas(divergente).getMotif()).isEqualTo(MatieresPremieresArticlesMigration.UNITE_DIVERGENTE);
        assertThat(cas(divergente).getCandidatsIds()).containsExactly(acide);
        assertThat(cas(conflit).getMotif()).isEqualTo(MatieresPremieresArticlesMigration.CONFLIT_CODE);
        assertThat(cas(conflit).getCandidatsIds()).containsExactly(gants);
        assertThat(cas(ambigu).getMotif()).isEqualTo(MatieresPremieresArticlesMigration.ARTICLE_AMBIGU);
        assertThat(cas(ambigu).getCandidatsIds()).hasSize(2);

        ProduitStock cree = mongoTemplate.findById(articleDe(nouvelle), ProduitStock.class);
        assertThat(cree.getCode()).isEqualTo("EAU-01");
        assertThat(cree.getLibelle()).isEqualTo("Eau déminéralisée");
        assertThat(cree.getFamille()).isEqualTo("MATIERES_PREMIERES");
        assertThat(cree.getUnite().name()).isEqualTo("L");
        assertThat(cree.isActif()).as("inactive comme la matière première").isFalse();

        Document lue = mongoTemplate.getCollection(COLLECTION).find(new Document("_id", new ObjectId(parCode))).first();
        assertThat(lue).doesNotContainKeys("code", "nom", "unite");
        assertThat(lue.getString("codeOrigine")).isEqualTo("sou 01");
        assertThat(lue.getString("nomOrigine")).isEqualTo("Soude");
        assertThat(lue.getLong("version")).isZero();
        assertThat(soldeChimie()).as("solde chimie inchangé").isEqualTo(soldeAvant);
        assertThat(matieres.getById(parCode).getNom()).isEqualTo("Soude caustique");
        assertThat(matieres.getById(divergente).getNom()).as("en attente : ancienne fiche montrée").isEqualTo("Acide citrique");

        Document r = mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", MatieresPremieresArticlesMigration.ID)).first();
        Document comptages = r.get("comptages", Document.class);
        assertThat(comptages.getInteger("lues")).isEqualTo(6);
        assertThat(comptages.getInteger("liesParCode") + comptages.getInteger("liesParLibelle")
                + comptages.getInteger("crees") + r.getList("rejets", Document.class).size())
                .as("source = liées + créées + en attente").isEqualTo(6);
        assertThat(r.toJson()).doesNotContain("Tensioactif", "Eau déminéralisée");

        long articles = mongoTemplate.count(new Query(), ProduitStock.class);
        migration.executer(Map.of());
        assertThat(mongoTemplate.count(new Query(), ProduitStock.class)).as("rejeu : rien de plus").isEqualTo(articles);
        assertThat(soldeChimie()).isEqualTo(soldeAvant);
    }

    @Test
    void decisions_du_fichier_puis_zero_cas_en_attente() {
        String acide = article("ACI-01", "Acide citrique", "MATIERES_PREMIERES", "KG");
        article("TEN-A", "Tensioactif", "MATIERES_PREMIERES", "KG");
        article("TEN-B", "Tensioactif", "MATIERES_PREMIERES", "KG");
        String divergente = mp("ACI-01", "Acide citrique", "L", 7.0, true);
        String ambigu = mp("", "Tensioactif", "KG", 20.0, true);
        migration.executer(Map.of());

        migration.executer(Map.of(
                divergente, new DecisionsMigration.Decision(divergente, Action.LIER, acide, "chimie", LE),
                ambigu, new DecisionsMigration.Decision(ambigu, Action.CREER, null, "chimie", LE)));

        assertThat(articleDe(divergente)).isEqualTo(acide);
        ProduitStock cree = mongoTemplate.findById(articleDe(ambigu), ProduitStock.class);
        assertThat(cree.getCode()).as("code vide : MP- + id").isEqualTo("MP-" + ambigu);
        assertThat(mongoTemplate.count(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_MP)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)).isZero();

        String autre = mp("ZZ", "Autre", "KG", 1.0, true);
        assertThatThrownBy(() -> migration.executer(Map.of(
                autre, new DecisionsMigration.Decision(autre, Action.IGNORER, null, "chimie", LE))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void l_index_code_unique_est_supprime_avant_le_rattachement() {
        mongoTemplate.getCollection(COLLECTION).createIndex(new Document("code", 1),
                new IndexOptions().name(MatieresPremieresArticlesMigration.INDEX_SUPPRIME).unique(true));
        mp("A", "Alpha", "KG", 1.0, true);
        mp("B", "Bêta", "KG", 1.0, true);

        migration.preparer();
        migration.executer(Map.of());

        List<String> noms = new ArrayList<>();
        mongoTemplate.getCollection(COLLECTION).listIndexes().forEach(i -> noms.add(i.getString("name")));
        assertThat(noms).doesNotContain(MatieresPremieresArticlesMigration.INDEX_SUPPRIME);
        assertThat(mongoTemplate.getCollection(COLLECTION).countDocuments(new Document("articleId",
                new Document("$type", "string")))).isEqualTo(2);
    }

    // ------------------------------------------------------------------ outils

    private String article(String code, String libelle, String famille, String unite) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("libelle", libelle).append("famille", famille).append("unite", unite)
                .append("actif", true).append("version", 0L));
        return id.toHexString();
    }

    private String mp(String code, String nom, String unite, double stock, boolean actif) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("nom", nom).append("unite", unite).append("quantiteEnStock", stock)
                .append("seuilCritique", 1.0).append("actif", actif));
        return id.toHexString();
    }

    private String articleDe(String mpId) {
        return mongoTemplate.getCollection(COLLECTION).find(new Document("_id", new ObjectId(mpId))).first()
                .getString("articleId");
    }

    private Rapprochement cas(String id) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_MP)
                .and("objetId").is(id)), Rapprochement.class);
    }

    private double soldeChimie() {
        double s = 0;
        for (Document d : mongoTemplate.getCollection(COLLECTION).find()) {
            s += d.getDouble("quantiteEnStock");
        }
        return s;
    }
}
