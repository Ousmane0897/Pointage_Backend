package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Dto.productionchimie.FicheFormulationDto;
import com.example.Pointage_Cleanic.Dto.productionchimie.MatierePremiereDto;
import com.example.Pointage_Cleanic.Enum.UniteChimie;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.productionchimie.FicheFormulation;
import com.example.Pointage_Cleanic.entities.productionchimie.IngredientFormulation;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.EmployeAlreadyExistsException;
import com.example.Pointage_Cleanic.services.productionchimie.FormulationService;
import com.example.Pointage_Cleanic.services.productionchimie.MatierePremiereService;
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
import org.springframework.data.mongodb.core.query.Update;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Matière première et formulation lues dans l'article (lot 1 / 1e, critères 2 et 3, E6, E7) :
 * l'article créé une fois au Stock est choisi par la Chimie ; code, libellé et unité viennent de
 * l'article ; le nom envoyé par le client pour un ingrédient est ignoré ; une liste de formules
 * résout ses articles en une requête.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MatiereFormulationArticleIT extends MongoTestContainer {

    @Autowired private MatierePremiereService matieres;
    @Autowired private FormulationService formulations;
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
        mongoTemplate.remove(new Query(), MatierePremiere.class);
        mongoTemplate.remove(new Query(), FicheFormulation.class);
    }

    private String article(String code, String libelle, String famille, UniteStock unite) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("libelle", libelle).append("famille", famille).append("unite", unite.name())
                .append("nature", NatureArticle.CONSOMMABLE.name()).append("actif", true).append("version", 0L));
        return id.toHexString();
    }

    private MatierePremiereDto matiere(String articleId) throws Exception {
        return matieres.create(MatierePremiereDto.builder().articleId(articleId).code("IGNORE").nom("Ignoré")
                .unite(UniteChimie.ML).seuilCritique(5.0).quantiteEnStock(40.0).build(), null);
    }

    @Test
    void la_matiere_premiere_lit_code_libelle_et_unite_dans_l_article() throws Exception {
        String soude = article("SOU-01", "Soude caustique", "MATIERES_PREMIERES", UniteStock.KG);

        MatierePremiereDto mp = matiere(soude);

        assertThat(mp.getCode()).isEqualTo("SOU-01");
        assertThat(mp.getNom()).isEqualTo("Soude caustique");
        assertThat(mp.getUnite()).isEqualTo(UniteChimie.KG);
        assertThat(mp.getQuantiteEnStock()).isEqualTo(40.0);
        Document enBase = mongoTemplate.getCollection("production_chimie_matieres_premieres").find().first();
        assertThat(enBase).doesNotContainKeys("code", "nom", "unite");
        assertThat(enBase.getString("articleId")).isEqualTo(soude);

        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(soude)),
                new Update().set("libelle", "Soude caustique 99 %"), ProduitStock.class);
        assertThat(matieres.getById(mp.getId()).getNom()).as("un seul endroit fait foi").isEqualTo("Soude caustique 99 %");
        assertThat(matieres.list(0, 20, "caustique", null, null).content()).hasSize(1);
    }

    @Test
    void article_hors_famille_unite_incompatible_ou_deja_pris_refuse() throws Exception {
        String gants = article("GAN-01", "Gants", "EPI_TENUES", UniteStock.PIECE);
        String carton = article("CAR-01", "Carton", "EMBALLAGES", UniteStock.CARTON);
        String bidon = article("BID-01", "Bidon 5 L", "EMBALLAGES", UniteStock.PIECE);

        assertThatThrownBy(() -> matiere(gants)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("famille");
        assertThatThrownBy(() -> matiere(carton)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unité");
        assertThatThrownBy(() -> matiere(null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("articleId");
        matiere(bidon);
        assertThatThrownBy(() -> matiere(bidon)).isInstanceOf(EmployeAlreadyExistsException.class);
    }

    @Test
    void desactivation_motivee_au_lieu_de_la_suppression() throws Exception {
        MatierePremiereDto mp = matiere(article("EAU-01", "Eau déminéralisée", "MATIERES_PREMIERES", UniteStock.L));
        assertThatThrownBy(() -> matieres.desactiver(mp.getId(), "court")).isInstanceOf(IllegalArgumentException.class);

        MatierePremiereDto inactive = matieres.desactiver(mp.getId(), "Plus utilisée en fabrication");
        assertThat(inactive.isActif()).isFalse();
        assertThat(inactive.getMotifDesactivation()).isEqualTo("Plus utilisée en fabrication");
        assertThat(matieres.reactiver(mp.getId()).isActif()).isTrue();
    }

    @Test
    void la_formulation_ignore_le_nom_envoye_et_lit_l_article() throws Exception {
        MatierePremiereDto soude = matiere(article("SOU-01", "Soude caustique", "MATIERES_PREMIERES", UniteStock.KG));

        FicheFormulationDto cree = formulations.create(FicheFormulationDto.builder().code("F-01").nom("Dégraissant")
                .quantiteRef(100.0).ingredients(new ArrayList<>(List.of(IngredientFormulation.builder()
                        .matierePremiereId(soude.getId()).matierePremiereNom("Nom inventé par le client")
                        .dosage(2.0).unite(UniteChimie.G).ordre(1).build()))).build());

        IngredientFormulation lu = cree.getIngredients().get(0);
        assertThat(lu.getMatierePremiereNom()).isEqualTo("Soude caustique");
        assertThat(lu.getArticleCode()).isEqualTo("SOU-01");
        assertThat(lu.getArticleLibelle()).isEqualTo("Soude caustique");
        assertThat(lu.getArticleUnite()).isEqualTo(UniteChimie.KG);
        assertThat(lu.getUnite()).as("unité du dosage, distincte").isEqualTo(UniteChimie.G);
        Document enBase = mongoTemplate.getCollection("production_chimie_formulations").find().first();
        Document ligne = enBase.getList("ingredients", Document.class).get(0);
        assertThat(ligne.getString("matierePremiereNom")).isEqualTo("Soude caustique");
        assertThat(ligne).doesNotContainKeys("articleCode", "articleLibelle", "articleUnite", "articleId");
    }

    @Test
    void une_liste_de_formules_resout_ses_articles_en_une_requete() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            ids.add(matiere(article("MP-" + i, "Matière " + i, "MATIERES_PREMIERES", UniteStock.KG)).getId());
        }
        for (int f = 0; f < 5; f++) {
            List<IngredientFormulation> lignes = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                lignes.add(IngredientFormulation.builder().matierePremiereId(ids.get((f + i) % 6)).dosage(1.0)
                        .unite(UniteChimie.KG).ordre(i).build());
            }
            formulations.create(FicheFormulationDto.builder().code("F-" + f).nom("Formule " + f)
                    .quantiteRef(10.0).ingredients(lignes).build());
        }

        long articlesLus;
        long matieresLues;
        try (CompteurRequetesMongo a = CompteurRequetesMongo.demarrer(mongoTemplate, ProduitStock.COLLECTION)) {
            var page = formulations.list(0, 20, null, null);
            assertThat(page.content()).hasSize(5);
            assertThat(page.content().get(0).getIngredients()).allMatch(l -> l.getArticleCode() != null);
            articlesLus = a.lectures();
        }
        try (CompteurRequetesMongo m = CompteurRequetesMongo.demarrer(mongoTemplate, "production_chimie_matieres_premieres")) {
            formulations.list(0, 20, null, null);
            matieresLues = m.lectures();
        }
        assertThat(articlesLus).as("articles de toute la liste en une requête").isEqualTo(1);
        assertThat(matieresLues).as("matières premières de toute la liste en une requête").isEqualTo(1);
    }
}
