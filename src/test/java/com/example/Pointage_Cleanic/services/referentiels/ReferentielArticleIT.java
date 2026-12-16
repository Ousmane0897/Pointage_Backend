package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Dto.stockv2.ProduitDto;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.Dto.productionchimie.MatierePremiereDto;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.services.productionchimie.MatierePremiereService;
import com.example.Pointage_Cleanic.Dto.terrain.ProduitPhytoDto;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import com.example.Pointage_Cleanic.services.terrain.PhytosanitaireService;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
import com.example.Pointage_Cleanic.services.terrain.MaterielService;
import com.example.Pointage_Cleanic.entities.stockv2.StockParSite;
import com.example.Pointage_Cleanic.exception.ReferentielArticleException;
import com.example.Pointage_Cleanic.repositories.stockv2.ProduitStockRepository;
import com.example.Pointage_Cleanic.services.stockv2.ProduitStockService;
import com.example.Pointage_Cleanic.services.stockv2.StockBalanceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Référentiel article unique (lot 1 / 1e, D8) : un article créé une fois au Stock, avec sa famille
 * (liste {@code stock.famillesArticles}) et sa nature ; plus de suppression, une désactivation
 * motivée, refusée (409 {@code ARTICLE_UTILISE}) tant que l'article est encore utilisé.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class ReferentielArticleIT extends MongoTestContainer {

    @Autowired private ProduitStockService service;
    @Autowired private ProduitStockRepository repository;
    @Autowired private StockBalanceService balance;
    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private MatierePremiereService matieres;
    @Autowired private PhytosanitaireService phyto;
    @Autowired private MaterielService materiel;

    @BeforeEach
    void preparer() {
        mongoTemplate.remove(new Query(), ProduitStock.class);
        mongoTemplate.remove(new Query(), StockParSite.class);
        mongoTemplate.remove(new Query(), MatierePremiere.class);
        mongoTemplate.remove(new Query(), ProduitPhytosanitaire.class);
        mongoTemplate.remove(new Query(), Materiel.class);
        AuthentificationTest.connecterSuperAdmin(mongoTemplate);
    }

    @AfterEach
    void deconnecter() {
        AuthentificationTest.deconnecter();
    }

    private ProduitDto nouvel(String code, String famille) {
        return ProduitDto.builder().code(code).libelle("Article " + code).famille(famille)
                .unite(UniteStock.PIECE).seuilAlerte(1).prixUnitaire(100).build();
    }

    @Test
    void creation_avec_famille_de_la_liste_et_nature_par_defaut() throws Exception {
        ProduitDto cree = service.create(nouvel("ART-1", "CONSOMMABLES"), null, null);

        assertThat(cree.getFamille()).isEqualTo("CONSOMMABLES");
        assertThat(cree.getFamilleLibelle()).isEqualTo("Consommables");
        assertThat(cree.getNature()).isEqualTo(NatureArticle.CONSOMMABLE);
        assertThat(cree.isActif()).isTrue();
        ProduitStock enBase = repository.findById(cree.getId()).orElseThrow();
        assertThat(enBase.getCreePar()).isNotBlank();
        assertThat(mongoTemplate.getCollection(ProduitStock.COLLECTION).countDocuments()).isEqualTo(1);
    }

    @Test
    void famille_absente_ou_inconnue_refusee_et_durable_sans_duree_refuse() {
        assertThatThrownBy(() -> service.create(nouvel("ART-2", null), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("famille");
        assertThatThrownBy(() -> service.create(nouvel("ART-3", "OUTILLAGE"), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("inconnue");
        assertThatThrownBy(() -> service.create(nouvel("ART-4", "MATERIEL"), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Durée de vie");
    }

    @Test
    void materiel_durable_avec_duree_de_vie() throws Exception {
        ProduitDto dto = nouvel("ART-5", "MATERIEL");
        dto.setDureeVieMois(36);
        ProduitDto cree = service.create(dto, null, null);
        assertThat(cree.getNature()).isEqualTo(NatureArticle.DURABLE);
        assertThat(cree.getDureeVieMois()).isEqualTo(36);
    }

    @Test
    void desactivation_refusee_avec_du_stock_puis_acceptee_une_fois_le_stock_a_zero() throws Exception {
        ProduitDto cree = service.create(nouvel("ART-6", "CONSOMMABLES"), null, null);
        balance.appliquerDelta(cree.getId(), null, 4.0);

        assertThatThrownBy(() -> service.desactiver(cree.getId(), "Article plus commandé"))
                .isInstanceOf(ReferentielArticleException.class)
                .hasMessageContaining("quantité en stock")
                .extracting("code").isEqualTo("ARTICLE_UTILISE");
        assertThat(repository.findById(cree.getId()).orElseThrow().isActif()).isTrue();

        balance.appliquerDelta(cree.getId(), null, -4.0);
        ProduitDto desactive = service.desactiver(cree.getId(), "Article plus commandé");
        assertThat(desactive.isActif()).isFalse();
        assertThat(desactive.getMotifDesactivation()).isEqualTo("Article plus commandé");
        assertThat(repository.findById(cree.getId())).isPresent();

        assertThat(service.reactiver(cree.getId()).isActif()).isTrue();
    }

    @Test
    void desactivation_refusee_tant_qu_une_matiere_premiere_active_le_designe() throws Exception {
        ProduitDto dto = nouvel("ART-9", "MATIERES_PREMIERES");
        dto.setUnite(UniteStock.KG);
        ProduitDto cree = service.create(dto, null, null);
        MatierePremiereDto mp = matieres.create(MatierePremiereDto.builder().articleId(cree.getId())
                .seuilCritique(1.0).build(), null);

        assertThatThrownBy(() -> service.desactiver(cree.getId(), "Article remplacé par un autre"))
                .isInstanceOf(ReferentielArticleException.class)
                .hasMessageContaining("matière première")
                .extracting("code").isEqualTo("ARTICLE_UTILISE");

        matieres.desactiver(mp.getId(), "Matière première arrêtée");
        assertThat(service.desactiver(cree.getId(), "Article remplacé par un autre").isActif()).isFalse();
    }

    @Test
    void desactivation_refusee_tant_qu_un_produit_phyto_actif_le_designe() throws Exception {
        ProduitDto dto = nouvel("PHY-1", "CONSOMMABLES");
        dto.setUnite(UniteStock.L);
        ProduitDto cree = service.create(dto, null, null);
        ProduitPhytoDto produit = phyto.createProduit(ProduitPhytoDto.builder().articleId(cree.getId())
                .nomCommercial("Ignoré").numeroHomologation("HOM-RA-1").build());
        assertThat(produit.getNomCommercial()).as("nom lu dans l'article").isEqualTo("Article PHY-1");

        assertThatThrownBy(() -> service.desactiver(cree.getId(), "Article remplacé par un autre"))
                .isInstanceOf(ReferentielArticleException.class)
                .hasMessageContaining("produit phytosanitaire")
                .extracting("code").isEqualTo("ARTICLE_UTILISE");

        phyto.desactiverProduit(produit.getId(), "Produit retiré du marché");
        assertThat(service.desactiver(cree.getId(), "Article remplacé par un autre").isActif()).isFalse();
    }

    @Test
    void desactivation_refusee_tant_qu_une_unite_du_parc_non_reformee_le_designe() throws Exception {
        ProduitDto dto = nouvel("MAT-1", "MATERIEL");
        dto.setDureeVieMois(48);
        ProduitDto cree = service.create(dto, null, null);
        Materiel unite = materiel.create(Materiel.builder().code("U-RA-1").nom("Autolaveuse").articleId(cree.getId()).build());

        assertThatThrownBy(() -> service.desactiver(cree.getId(), "Article remplacé par un autre"))
                .isInstanceOf(ReferentielArticleException.class)
                .hasMessageContaining("unité(s) de matériel")
                .extracting("code").isEqualTo("ARTICLE_UTILISE");

        materiel.panne(unite.getId(), "Courroie cassée");
        assertThatThrownBy(() -> service.desactiver(cree.getId(), "Article remplacé par un autre"))
                .as("une unité en panne reste dans le parc").isInstanceOf(ReferentielArticleException.class);

        materiel.desactiver(unite.getId(), "Machine réformée");
        assertThat(service.desactiver(cree.getId(), "Article remplacé par un autre").isActif()).isFalse();
    }

    @Test
    void motif_trop_court_refuse() throws Exception {
        ProduitDto cree = service.create(nouvel("ART-7", "CONSOMMABLES"), null, null);
        assertThatThrownBy(() -> service.desactiver(cree.getId(), "non"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void le_formulaire_ne_change_pas_l_etat_actif() throws Exception {
        ProduitDto cree = service.create(nouvel("ART-8", "CONSOMMABLES"), null, null);
        ProduitDto modif = nouvel("ART-8", "CONSOMMABLES");
        modif.setActif(false);
        assertThat(service.update(cree.getId(), modif, null, null, false, false).isActif()).isTrue();
    }
}
