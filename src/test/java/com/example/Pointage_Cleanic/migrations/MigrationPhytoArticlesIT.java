package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.terrain.ProduitPhytoDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.TerrainConflitException;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.terrain.PhytosanitaireService;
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
import java.util.Map;

import static com.example.Pointage_Cleanic.migrations.PhytoArticlesMigration.COLLECTION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migration 0044 (produits phyto rattachés aux articles, lot 1 / 1e) et règles du produit phyto
 * lié : lien par nom, création (Q-e3), cas en attente, décisions, rejeu ; nom lu dans l'article,
 * article hors famille ou déjà pris refusé.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationPhytoArticlesIT extends MongoTestContainer {

    private static final LocalDate LE = LocalDate.of(2026, 12, 15);

    @Autowired private PhytoArticlesMigration migration;
    @Autowired private PhytosanitaireService service;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(), ProduitStock.class);
        mongoTemplate.getCollection(COLLECTION).deleteMany(new Document());
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_PHYTO)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(PhytoArticlesMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void lien_par_nom_creation_et_cas_en_attente() {
        String roundup = article("RND-1", "Roundup Pro", "CONSOMMABLES");
        String engrais = article("ENG-1", "Engrais NPK", "MATIERES_PREMIERES");
        article("FON-A", "Fongicide", "CONSOMMABLES");
        article("FON-B", "Fongicide", "CONSOMMABLES");
        article("PHY-MIRAH-2020-1", "Autre chose", "CONSOMMABLES");

        String lie = phyto("ROUNDUP pro", "MIRAH-2021-0457", true);
        String conflitFamille = phyto("Engrais NPK", "H-2", true);
        String ambigu = phyto("Fongicide", "H-3", true);
        String nouveau = phyto("Karaté Zeon", " mirah 2022/0001 ", false);
        String codePris = phyto("Inconnu", "MIRAH 2020 1", true);

        migration.executer(Map.of());

        assertThat(articleDe(lie)).isEqualTo(roundup);
        assertThat(cas(conflitFamille).getMotif()).isEqualTo(PhytoArticlesMigration.CONFLIT_CODE);
        assertThat(cas(conflitFamille).getCandidatsIds()).containsExactly(engrais);
        assertThat(cas(ambigu).getMotif()).isEqualTo(PhytoArticlesMigration.ARTICLE_AMBIGU);
        assertThat(cas(codePris).getMotif()).isEqualTo(PhytoArticlesMigration.CONFLIT_CODE);

        ProduitStock cree = mongoTemplate.findById(articleDe(nouveau), ProduitStock.class);
        assertThat(cree.getCode()).isEqualTo("PHY-MIRAH-2022-0001");
        assertThat(cree.getLibelle()).isEqualTo("Karaté Zeon");
        assertThat(cree.getFamille()).isEqualTo("CONSOMMABLES");
        assertThat(cree.isActif()).isFalse();

        Document lu = mongoTemplate.getCollection(COLLECTION).find(new Document("_id", new ObjectId(lie))).first();
        assertThat(lu).doesNotContainKey("nomCommercial");
        assertThat(lu.getString("nomCommercialOrigine")).isEqualTo("ROUNDUP pro");
        assertThat(service.getProduit(lie).getNomCommercial()).isEqualTo("Roundup Pro");
        assertThat(service.getProduit(ambigu).getNomCommercial()).as("en attente : ancien nom").isEqualTo("Fongicide");

        long articles = mongoTemplate.count(new Query(), ProduitStock.class);
        migration.executer(Map.of());
        assertThat(mongoTemplate.count(new Query(), ProduitStock.class)).as("rejeu").isEqualTo(articles);
    }

    @Test
    void decisions_puis_zero_cas_en_attente() {
        String fongA = article("FON-A", "Fongicide", "CONSOMMABLES");
        article("FON-B", "Fongicide", "CONSOMMABLES");
        String ambigu = phyto("Fongicide", "H-3", true);
        String autre = phyto("Fongicide", "H-4", true);
        migration.executer(Map.of());

        migration.executer(Map.of(
                ambigu, new DecisionsMigration.Decision(ambigu, Action.LIER, fongA, "terrain", LE),
                autre, new DecisionsMigration.Decision(autre, Action.CREER, null, "terrain", LE)));

        assertThat(articleDe(ambigu)).isEqualTo(fongA);
        assertThat(mongoTemplate.findById(articleDe(autre), ProduitStock.class).getCode()).isEqualTo("PHY-H-4");
        assertThat(mongoTemplate.count(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_PHYTO)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)).isZero();
    }

    @Test
    void creation_par_l_api_article_obligatoire_consommable_et_unique() {
        String engrais = article("ENG-1", "Engrais NPK", "MATIERES_PREMIERES");
        String herbicide = article("HER-1", "Herbicide total", "CONSOMMABLES");

        assertThatThrownBy(() -> service.createProduit(dto(null, "H-10")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("articleId");
        assertThatThrownBy(() -> service.createProduit(dto(engrais, "H-11")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("consommable");
        ProduitPhytoDto cree = service.createProduit(dto(herbicide, "H-12"));
        assertThat(cree.getNomCommercial()).isEqualTo("Herbicide total");
        assertThat(cree.getArticleCode()).isEqualTo("HER-1");
        assertThat(cree.isActif()).isTrue();
        assertThatThrownBy(() -> service.createProduit(dto(herbicide, "H-13"))).isInstanceOf(TerrainConflitException.class);

        assertThat(service.desactiverProduit(cree.getId(), "Produit retiré du marché").isActif()).isFalse();
        assertThat(service.reactiverProduit(cree.getId()).isActif()).isTrue();
    }

    // ------------------------------------------------------------------ outils

    private static ProduitPhytoDto dto(String articleId, String homologation) {
        return ProduitPhytoDto.builder().articleId(articleId).nomCommercial("Nom du client ignoré")
                .numeroHomologation(homologation).doseRecommandee("2 L/ha").build();
    }

    private String article(String code, String libelle, String famille) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("libelle", libelle).append("famille", famille).append("unite", "L")
                .append("actif", true).append("version", 0L));
        return id.toHexString();
    }

    private String phyto(String nom, String homologation, boolean actif) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(COLLECTION).insertOne(new Document("_id", id).append("nomCommercial", nom)
                .append("numeroHomologation", homologation).append("actif", actif));
        return id.toHexString();
    }

    private String articleDe(String id) {
        return mongoTemplate.getCollection(COLLECTION).find(new Document("_id", new ObjectId(id))).first()
                .getString("articleId");
    }

    private Rapprochement cas(String id) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_PHYTO)
                .and("objetId").is(id)), Rapprochement.class);
    }
}
