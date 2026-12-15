package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementArticleRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementArticleRequest.Action;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementArticleDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.Enum.terrain.TypeMateriel;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.migrations.ArticlesFamillesMigration;
import com.example.Pointage_Cleanic.migrations.ArticlesLegacyMigration;
import com.example.Pointage_Cleanic.migrations.MaterielArticlesMigration;
import com.example.Pointage_Cleanic.migrations.MatieresPremieresArticlesMigration;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * « Cas à trancher » du catalogue (lot 1 / 1e, B8) : la décision de l'écran est appliquée par la
 * migration rejouée (même règle que le fichier de décisions) ; actions permises selon le cas ; un
 * cas tranché ne l'est pas deux fois (409).
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class RapprochementArticlesIT extends MongoTestContainer {

    private static final String MOTIF = "Décision prise en revue du catalogue";

    @Autowired private RapprochementArticlesService service;
    @Autowired private ArticlesFamillesMigration familles;
    @Autowired private ArticlesLegacyMigration legacy;
    @Autowired private MaterielArticlesMigration materiel;
    @Autowired private MatieresPremieresArticlesMigration matieres;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    void preparer() {
        nettoyer();
        AuthentificationTest.connecterSuperAdmin(mongoTemplate);
    }

    @AfterEach
    void finir() {
        nettoyer();
        AuthentificationTest.deconnecter();
    }

    private void nettoyer() {
        mongoTemplate.remove(new Query(), ProduitStock.class);
        mongoTemplate.getCollection(MaterielArticlesMigration.COLLECTION).deleteMany(new Document());
        mongoTemplate.getCollection(MatieresPremieresArticlesMigration.COLLECTION).deleteMany(new Document());
        mongoTemplate.dropCollection(ArticlesLegacyMigration.SOURCE);
        mongoTemplate.dropCollection(ArticlesLegacyMigration.ARCHIVE);
        mongoTemplate.remove(new Query(Criteria.where("nature").in(NatureRapprochement.ARTICLE_FAMILLE,
                NatureRapprochement.ARTICLE_LEGACY, NatureRapprochement.ARTICLE_MATERIEL, NatureRapprochement.ARTICLE_MP)),
                Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(ArticlesFamillesMigration.ID,
                ArticlesLegacyMigration.ID, MaterielArticlesMigration.ID, MatieresPremieresArticlesMigration.ID)),
                RapportMigration.COLLECTION);
    }

    @Test
    void groupe_du_parc_cree_puis_deja_tranche() {
        String m1 = unite("MONO-1", "Monobrosse 43 cm");
        String m2 = unite("MONO-2", "MONOBROSSE 43 CM");
        String conso = article("CONS-01", "Détergent", "CONSOMMABLES", null);
        materiel.executer(Map.of());

        RapprochementArticleDto cas = service.lister(null, NatureRapprochement.ARTICLE_MATERIEL).get(0);
        assertThat(cas.unites()).extracting(RapprochementArticleDto.UniteMateriel::code).containsExactlyInAnyOrder("MONO-1", "MONO-2");
        assertThat(cas.objet().libelle()).isEqualTo("monobrosse 43 cm");

        assertThatThrownBy(() -> service.decider(cas.id(), decision(Action.IGNORER, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.decider(cas.id(), decision(Action.LIER, conso)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("matériel");

        RapprochementArticleDto tranche = service.decider(cas.id(), decision(Action.CREER, "MAT-MONO-43"));
        assertThat(tranche.statut()).isEqualTo(StatutRapprochement.TRAITE);
        assertThat(tranche.decision().auteurNom()).isNotBlank();
        String article = articleDe(m1);
        assertThat(articleDe(m2)).isEqualTo(article);
        assertThat(mongoTemplate.findById(article, ProduitStock.class).getCode()).isEqualTo("MAT-MONO-43");

        assertThatThrownBy(() -> service.decider(cas.id(), decision(Action.CREER, null)))
                .isInstanceOf(StockConflitException.class);
        assertThat(service.lister(null, NatureRapprochement.ARTICLE_MATERIEL)).isEmpty();
    }

    @Test
    void produit_de_l_ancien_catalogue_lie_a_un_article() {
        String cible = article("ART-01", "Javel concentrée", "CONSOMMABLES", null);
        String orphelin = legacyProduit("Produit sans équivalent");
        legacy.executer(Map.of());

        RapprochementArticleDto cas = service.lister(null, NatureRapprochement.ARTICLE_LEGACY).get(0);
        assertThat(cas.objetId()).isEqualTo(orphelin);
        assertThat(cas.objet().libelle()).isEqualTo("Produit sans équivalent");
        assertThatThrownBy(() -> service.decider(cas.id(), decision(Action.LIER, "inconnu")))
                .isInstanceOf(IllegalArgumentException.class);

        service.decider(cas.id(), decision(Action.LIER, cible));

        Document article = mongoTemplate.getCollection(ProduitStock.COLLECTION).find(new Document("_id", new ObjectId(cible))).first();
        assertThat(article.getList("idsHistoriques", String.class)).contains(ArticlesLegacyMigration.SOURCE + ":" + orphelin);
    }

    @Test
    void matiere_premiere_d_unite_divergente_liee_a_un_article_de_meme_unite() {
        String kg = article("ACI-01", "Acide citrique", "MATIERES_PREMIERES", null, "KG");
        String litre = article("ACI-01-L", "Acide citrique liquide", "MATIERES_PREMIERES", null, "L");
        String conso = article("CONS-02", "Éponge", "CONSOMMABLES", null, "L");
        ObjectId mp = new ObjectId();
        mongoTemplate.getCollection(MatieresPremieresArticlesMigration.COLLECTION).insertOne(new Document("_id", mp)
                .append("code", "ACI-01").append("nom", "Acide citrique").append("unite", "L")
                .append("quantiteEnStock", 7.0).append("actif", true));
        matieres.executer(Map.of());

        RapprochementArticleDto cas = service.lister(null, NatureRapprochement.ARTICLE_MP).get(0);
        assertThat(cas.motif()).isEqualTo(MatieresPremieresArticlesMigration.UNITE_DIVERGENTE);
        assertThat(cas.articles()).extracting(RapprochementArticleDto.ArticleCandidat::id).containsExactly(kg);
        assertThat(cas.objet().code()).isEqualTo("ACI-01");
        assertThatThrownBy(() -> service.decider(cas.id(), decision(Action.IGNORER, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.decider(cas.id(), decision(Action.LIER, conso)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("matière première");

        service.decider(cas.id(), decision(Action.LIER, litre));

        assertThat(mongoTemplate.getCollection(MatieresPremieresArticlesMigration.COLLECTION)
                .find(new Document("_id", mp)).first().getString("articleId")).isEqualTo(litre);
    }

    @Test
    void famille_inconnue_puis_reclassement() {
        String sansFamille = article("ART-X", "Produit à classer", null, "AUTRE");
        String bidon = article("ART-B", "Bidon 5 L vide", "CONSOMMABLES", "CONSOMMABLE");
        familles.executer(Map.of());

        List<RapprochementArticleDto> cas = service.lister(null, NatureRapprochement.ARTICLE_FAMILLE);
        RapprochementArticleDto inconnu = cas.stream().filter(c -> c.objetId().equals(sansFamille)).findFirst().orElseThrow();
        RapprochementArticleDto reclassement = cas.stream().filter(c -> c.objetId().equals(bidon)).findFirst().orElseThrow();
        assertThat(reclassement.familles()).containsExactly("EMBALLAGES");
        assertThat(inconnu.objet().code()).isEqualTo("ART-X");

        assertThatThrownBy(() -> service.decider(inconnu.id(), decision(Action.IGNORER, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.decider(inconnu.id(), decision(Action.LIER, "PAS_UNE_FAMILLE")))
                .isInstanceOf(IllegalArgumentException.class);

        service.decider(inconnu.id(), decision(Action.LIER, "EPI_TENUES"));
        service.decider(reclassement.id(), decision(Action.LIER, "EMBALLAGES"));

        assertThat(mongoTemplate.findById(sansFamille, ProduitStock.class).getFamille()).isEqualTo("EPI_TENUES");
        assertThat(mongoTemplate.findById(bidon, ProduitStock.class).getFamille()).isEqualTo("EMBALLAGES");

        familles.executer(Map.of());
        assertThat(service.lister(null, NatureRapprochement.ARTICLE_FAMILLE)).as("rejeu : rien ne se rouvre").isEmpty();
        assertThat(mongoTemplate.findById(bidon, ProduitStock.class).getFamille()).isEqualTo("EMBALLAGES");
    }

    private static DecisionRapprochementArticleRequest decision(Action action, String cible) {
        return new DecisionRapprochementArticleRequest(action, cible, MOTIF, null);
    }

    private String unite(String code, String nom) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(MaterielArticlesMigration.COLLECTION).insertOne(new Document("_id", id)
                .append("code", code).append("nom", nom).append("type", TypeMateriel.MONOBROSSE.name())
                .append("statut", "EN_SERVICE"));
        return id.toHexString();
    }

    private String article(String code, String libelle, String famille, String typeProduit) {
        return article(code, libelle, famille, typeProduit, "PIECE");
    }

    private String article(String code, String libelle, String famille, String typeProduit, String unite) {
        ObjectId id = new ObjectId();
        Document d = new Document("_id", id).append("code", code).append("libelle", libelle)
                .append("unite", unite).append("actif", true).append("version", 0L);
        if (famille != null) {
            d.append("famille", famille);
        }
        if (typeProduit != null) {
            d.append("typeProduit", typeProduit);
        }
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(d);
        return id.toHexString();
    }

    private String legacyProduit(String nom) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ArticlesLegacyMigration.SOURCE).insertOne(new Document("_id", id)
                .append("nomProduit", nom).append("uniteDeMesure", "L"));
        return id.toHexString();
    }

    private String articleDe(String id) {
        return mongoTemplate.getCollection(MaterielArticlesMigration.COLLECTION).find(new Document("_id", new ObjectId(id)))
                .first().getString("articleId");
    }
}
