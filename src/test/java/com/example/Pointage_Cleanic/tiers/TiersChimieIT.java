package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Dto.productionchimie.MatierePremiereDto;
import com.example.Pointage_Cleanic.Dto.productionchimie.MouvementStockChimieDto;
import com.example.Pointage_Cleanic.Dto.productionchimie.ReceptionMpPayload;
import com.example.Pointage_Cleanic.Dto.terrain.ProduitPhytoDto;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.Enum.terrain.CategoriePhyto;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.entities.productionchimie.MouvementStockChimie;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import com.example.Pointage_Cleanic.services.productionchimie.MatierePremiereService;
import com.example.Pointage_Cleanic.services.productionchimie.MouvementStockChimieService;
import com.example.Pointage_Cleanic.services.terrain.PhytosanitaireService;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Fournisseurs dans la Chimie et le Terrain (lot 1 / 1f, B6 ; critères 3 et 5) : la matière
 * première et le produit phyto n'ont plus de fournisseur propre, ils lisent celui de leur article
 * (l'ancien texte reste en {@code fournisseurOrigine}) ; la réception chimie désigne son
 * fournisseur par identifiant, par défaut le fournisseur principal de l'article, et recopie sa
 * raison sociale ; le texte de la requête n'est plus lu.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class TiersChimieIT extends MongoTestContainer {

    private static final String PREFIXE = "TiersChimie IT ";
    private static final String CODE = "TCHM-";

    @Autowired private MatierePremiereService matieres;
    @Autowired private MouvementStockChimieService mouvements;
    @Autowired private PhytosanitaireService phyto;
    @Autowired private MongoTemplate mongoTemplate;

    private String principal;
    private String autre;
    private String articleMp;
    private String mpId;

    @BeforeEach
    void preparer() {
        nettoyer();
        principal = fournisseur("1", "Senchimie");
        autre = fournisseur("2", "Chimie Afrique");
        articleMp = mongoTemplate.insert(ProduitStock.builder().code(CODE + "MP").libelle("Soude caustique")
                .famille("MATIERES_PREMIERES").unite(UniteStock.KG).seuilAlerte(0).actif(true)
                .fournisseurPrincipalId(principal).fournisseurPrincipal(PREFIXE + "Senchimie").build()).getId();
        mpId = mongoTemplate.insert(MatierePremiere.builder().articleId(articleMp).seuilCritique(1.0)
                .quantiteEnStock(10.0).fournisseurOrigine("SENCHIM ancien").actif(true).build()).getId();
        AuthentificationTest.connecterSuperAdmin(mongoTemplate);
    }

    @AfterEach
    void nettoyer() {
        AuthentificationTest.deconnecter();
        List<String> articles = mongoTemplate.find(new Query(Criteria.where("code").regex("^" + CODE)), ProduitStock.class)
                .stream().map(ProduitStock::getId).toList();
        List<String> mps = mongoTemplate.find(new Query(Criteria.where("articleId").in(articles)), MatierePremiere.class)
                .stream().map(MatierePremiere::getId).toList();
        mongoTemplate.remove(new Query(Criteria.where("matierePremiereId").in(mps)), MouvementStockChimie.class);
        mongoTemplate.remove(new Query(Criteria.where("articleId").in(articles)), MatierePremiere.class);
        mongoTemplate.remove(new Query(Criteria.where("articleId").in(articles)), ProduitPhytosanitaire.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), ProduitStock.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), Fournisseur.class);
    }

    private String fournisseur(String suffixe, String nom) {
        return mongoTemplate.insert(Fournisseur.builder().code(CODE + suffixe).raisonSociale(PREFIXE + nom)
                .raisonSocialeNormalisee("tierschimie it " + nom.toLowerCase()).actif(true).build()).getId();
    }

    @Test
    void la_matiere_premiere_lit_le_fournisseur_de_son_article() {
        MatierePremiereDto mp = matieres.getById(mpId);
        assertThat(mp.getFournisseurId()).isEqualTo(principal);
        assertThat(mp.getFournisseur()).isEqualTo(PREFIXE + "Senchimie");
        assertThat(mp.getFournisseurOrigine()).as("ancien texte gardé").isEqualTo("SENCHIM ancien");

        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(articleMp)),
                new Update().unset("fournisseurPrincipalId").unset("fournisseurPrincipal"), ProduitStock.class);
        MatierePremiereDto sansFournisseur = matieres.getById(mpId);
        assertThat(sansFournisseur.getFournisseurId()).isNull();
        assertThat(sansFournisseur.getFournisseur()).as("à défaut, l'ancien texte").isEqualTo("SENCHIM ancien");
        Document brut = mongoTemplate.getCollection("production_chimie_matieres_premieres")
                .find(new Document("_id", new org.bson.types.ObjectId(mpId))).first();
        assertThat(brut).doesNotContainKey("fournisseur").doesNotContainKey("fournisseurId");
    }

    @Test
    void reception_fournisseur_par_identifiant_par_defaut_celui_de_l_article() {
        MouvementStockChimieDto parDefaut = mouvements.createReception(ReceptionMpPayload.builder()
                .matierePremiereId(mpId).quantite(5.0).fournisseur("PIRATE").build());
        assertThat(parDefaut.getFournisseurId()).as("fournisseur principal de l'article").isEqualTo(principal);
        assertThat(parDefaut.getFournisseur()).isEqualTo(PREFIXE + "Senchimie");
        assertThat(mongoTemplate.findById(mpId, MatierePremiere.class).getQuantiteEnStock()).isEqualTo(15.0);

        MouvementStockChimieDto choisi = mouvements.createReception(ReceptionMpPayload.builder()
                .matierePremiereId(mpId).quantite(1.0).fournisseurId(autre).build());
        assertThat(choisi.getFournisseurId()).isEqualTo(autre);
        assertThat(choisi.getFournisseur()).isEqualTo(PREFIXE + "Chimie Afrique");

        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(autre)), new Update().set("actif", false), Fournisseur.class);
        assertThatThrownBy(() -> mouvements.createReception(ReceptionMpPayload.builder()
                .matierePremiereId(mpId).quantite(1.0).fournisseurId(autre).build()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("désactivé");
        assertThat(mongoTemplate.findById(mpId, MatierePremiere.class).getQuantiteEnStock())
                .as("refus sans effet sur le stock").isEqualTo(16.0);

        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(articleMp)),
                new Update().unset("fournisseurPrincipalId").unset("fournisseurPrincipal"), ProduitStock.class);
        MouvementStockChimieDto texteSeul = mouvements.createReception(ReceptionMpPayload.builder()
                .matierePremiereId(mpId).quantite(1.0).fournisseur("Fournisseur en texte").build());
        assertThat(texteSeul.getFournisseur()).as("aucun fournisseur en texte seul").isNull();
        assertThat(texteSeul.getFournisseurId()).isNull();
    }

    @Test
    void le_produit_phyto_lit_le_fournisseur_de_son_article() {
        String articlePhyto = mongoTemplate.insert(ProduitStock.builder().code(CODE + "PHY").libelle("Désherbant")
                .famille("CONSOMMABLES").unite(UniteStock.L).seuilAlerte(0).actif(true)
                .fournisseurPrincipalId(principal).fournisseurPrincipal(PREFIXE + "Senchimie").build()).getId();
        ProduitPhytoDto cree = phyto.createProduit(ProduitPhytoDto.builder().articleId(articlePhyto)
                .numeroHomologation(CODE + "HOMOL-1").categorie(CategoriePhyto.HERBICIDE)
                .fournisseur("Fournisseur en texte").build());
        assertThat(cree.getFournisseurId()).isEqualTo(principal);
        assertThat(cree.getFournisseur()).as("lu dans l'article, texte de la requête ignoré").isEqualTo(PREFIXE + "Senchimie");
        Document brut = mongoTemplate.getCollection("produits_phyto")
                .find(new Document("_id", new org.bson.types.ObjectId(cree.getId()))).first();
        assertThat(brut).doesNotContainKey("fournisseur").doesNotContainKey("fournisseurId");
    }
}
