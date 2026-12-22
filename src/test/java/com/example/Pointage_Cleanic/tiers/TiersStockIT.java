package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Dto.stockv2.BonEntreeDto;
import com.example.Pointage_Cleanic.Dto.stockv2.BonEntreePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.BonSortieDto;
import com.example.Pointage_Cleanic.Dto.stockv2.BonSortiePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.ChantierDto;
import com.example.Pointage_Cleanic.Dto.stockv2.ChantierPayload;
import com.example.Pointage_Cleanic.Dto.stockv2.ConsommationDestinataireDto;
import com.example.Pointage_Cleanic.Dto.stockv2.DestinatairePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.LignePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitBulkRequest;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitBulkResponse;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitDto;
import com.example.Pointage_Cleanic.Dto.stockv2.SuggestionApproDto;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeDestinataire;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeEntree;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeSortie;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.entities.stockv2.BonSortie;
import com.example.Pointage_Cleanic.entities.stockv2.Chantier;
import com.example.Pointage_Cleanic.entities.stockv2.MouvementStock;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.stockv2.StockParSite;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.services.stockv2.ApprovisionnementService;
import com.example.Pointage_Cleanic.services.stockv2.BonEntreeService;
import com.example.Pointage_Cleanic.services.stockv2.BonSortieService;
import com.example.Pointage_Cleanic.services.stockv2.ChantierService;
import com.example.Pointage_Cleanic.services.stockv2.ConsommationStockService;
import com.example.Pointage_Cleanic.services.stockv2.ProduitStockService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.LocalDate;
import java.util.List;

import static com.example.Pointage_Cleanic.services.stockv2.StockBalanceService.ENTREPOT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Clients et fournisseurs dans le Stock (lot 1 / 1f, B5 ; critères 2, 3 et 5) : le bon de sortie
 * (destinataire CLIENT), le chantier, le bon d'entrée, l'article et son import désignent un tiers
 * par identifiant ; la raison sociale est un instantané écrit par le serveur. <b>Aucun nouveau
 * document ne porte un client ou un fournisseur en texte seul</b> : le texte de la requête n'est
 * plus lu. La consommation par destinataire regroupe par fiche client.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class TiersStockIT extends MongoTestContainer {

    private static final String PREFIXE = "TiersStock IT ";
    private static final String CODE = "TSTK-";
    private static final String SITE = "tiersStockSite";

    @Autowired private BonSortieService bonSortieService;
    @Autowired private BonEntreeService bonEntreeService;
    @Autowired private ChantierService chantierService;
    @Autowired private ProduitStockService produitService;
    @Autowired private ApprovisionnementService approvisionnement;
    @Autowired private ConsommationStockService consommation;
    @Autowired private MongoTemplate mongoTemplate;

    private String clientId;
    private String fournisseurId;
    private String produitId;

    @BeforeEach
    void preparer() {
        nettoyer();
        mongoTemplate.save(SiteClient.builder().id(SITE).code(CODE + "SITE").nom("Site tiers").ville("Dakar").actif(true).build());
        clientId = mongoTemplate.insert(Client.builder().code(CODE + "CLI").raisonSociale(PREFIXE + "Sonatel")
                .raisonSocialeNormalisee("tiersstock it sonatel").actif(true).build()).getId();
        fournisseurId = mongoTemplate.insert(Fournisseur.builder().code(CODE + "FRS").raisonSociale(PREFIXE + "Senchimie")
                .raisonSocialeNormalisee("tiersstock it senchimie").actif(true).build()).getId();
        produitId = mongoTemplate.insert(ProduitStock.builder().code(CODE + "P1").libelle("Savon").famille("CONSOMMABLES")
                .unite(UniteStock.PIECE).seuilAlerte(5).prixUnitaire(1000L).actif(true).build()).getId();
        mongoTemplate.insert(StockParSite.builder().produitId(produitId).siteId(ENTREPOT).quantite(100).build());
        AuthentificationTest.connecterSuperAdmin(mongoTemplate);
    }

    @AfterEach
    void nettoyer() {
        AuthentificationTest.deconnecter();
        List<String> produits = mongoTemplate.find(new Query(Criteria.where("code").regex("^" + CODE)), ProduitStock.class)
                .stream().map(ProduitStock::getId).toList();
        mongoTemplate.remove(new Query(Criteria.where("produitId").in(produits)), StockParSite.class);
        mongoTemplate.remove(new Query(Criteria.where("produitId").in(produits)), MouvementStock.class);
        mongoTemplate.remove(new Query(Criteria.where("lignes.produitId").in(produits)), BonSortie.class);
        mongoTemplate.remove(new Query(Criteria.where("lignes.produitId").in(produits)), BonEntree.class);
        mongoTemplate.remove(new Query(Criteria.where("nom").regex("^" + PREFIXE)), Chantier.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), ProduitStock.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), SiteClient.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), Client.class);
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + CODE)), Fournisseur.class);
    }

    private BonSortiePayload sortieClient(DestinatairePayload destinataire) {
        return BonSortiePayload.builder().type(TypeSortie.CONSOMMATION_INTERNE).date(LocalDate.of(2026, 5, 10))
                .siteSourceId(SITE).destinataire(destinataire)
                .lignes(List.of(LignePayload.builder().produitId(produitId).quantite(2).build())).build();
    }

    private BonEntreePayload.BonEntreePayloadBuilder entree(TypeEntree type) {
        return BonEntreePayload.builder().type(type).siteDestinationId(SITE)
                .lignes(List.of(LignePayload.builder().produitId(produitId).quantite(3).build()));
    }

    @Test
    void bon_de_sortie_client_par_identifiant_et_consommation_regroupee_par_fiche() {
        BonSortieDto bon = bonSortieService.creer(sortieClient(DestinatairePayload.builder().type(TypeDestinataire.CLIENT)
                .clientId(clientId).clientNom("PIRATE").build()));
        assertThat(bon.getDestinataire().getClientId()).isEqualTo(clientId);
        assertThat(bon.getDestinataire().getClientNom()).as("instantané lu dans la fiche").isEqualTo(PREFIXE + "Sonatel");
        bonSortieService.soumettre(bon.getId());
        bonSortieService.valider(bon.getId(), null);

        // La fiche change de raison sociale : le premier bon garde son instantané, le regroupement suit l'id.
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(clientId)),
                new Update().set("raisonSociale", PREFIXE + "Sonatel SA"), Client.class);
        BonSortieDto second = bonSortieService.creer(sortieClient(DestinatairePayload.builder()
                .type(TypeDestinataire.CLIENT).clientId(clientId).build()));
        assertThat(second.getDestinataire().getClientNom()).isEqualTo(PREFIXE + "Sonatel SA");
        bonSortieService.soumettre(second.getId());
        bonSortieService.valider(second.getId(), null);
        assertThat(bonSortieService.getById(bon.getId()).getDestinataire().getClientNom())
                .as("historique figé").isEqualTo(PREFIXE + "Sonatel");

        List<ConsommationDestinataireDto> parDestinataire = consommation.parDestinataire(null, produitId, null, null);
        assertThat(parDestinataire).hasSize(1);
        assertThat(parDestinataire.get(0).getDestinataireId()).isEqualTo(clientId);
        assertThat(parDestinataire.get(0).getNbSorties()).isEqualTo(2);
    }

    @Test
    void aucun_nouveau_document_ne_porte_un_tiers_en_texte_seul() throws Exception {
        assertThatThrownBy(() -> bonSortieService.creer(sortieClient(DestinatairePayload.builder()
                .type(TypeDestinataire.CLIENT).clientNom("Client en texte").build())))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("clientId obligatoire");

        assertThatThrownBy(() -> bonEntreeService.creer(entree(TypeEntree.ACHAT_FOURNISSEUR).fournisseur("Texte seul").build()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fournisseur obligatoire");
        BonEntreeDto reintegration = bonEntreeService.creer(entree(TypeEntree.REINTEGRATION).fournisseur("Texte seul").build());
        assertThat(reintegration.getFournisseur()).as("texte ignoré").isNull();
        assertThat(reintegration.getFournisseurId()).isNull();

        ChantierDto chantier = chantierService.creer(ChantierPayload.builder().nom(PREFIXE + "Texte")
                .client("Client en texte").dateDebut(LocalDate.of(2026, 6, 1)).build());
        assertThat(chantier.getClient()).isNull();
        assertThat(chantier.getClientId()).isNull();

        ProduitDto article = produitService.create(ProduitDto.builder().code(CODE + "P2").libelle("Gants")
                .famille("CONSOMMABLES").unite(UniteStock.PIECE).seuilAlerte(1)
                .fournisseurPrincipal("Fournisseur en texte").build(), null, null);
        assertThat(article.getFournisseurPrincipal()).isNull();
        assertThat(mongoTemplate.findById(article.getId(), ProduitStock.class).getFournisseurPrincipal()).isNull();
    }

    @Test
    void bon_d_entree_et_chantier_lisent_le_tiers_par_identifiant() throws Exception {
        BonEntreeDto achat = bonEntreeService.creer(entree(TypeEntree.ACHAT_FOURNISSEUR)
                .fournisseurId(fournisseurId).fournisseur("PIRATE").build());
        assertThat(achat.getFournisseurId()).isEqualTo(fournisseurId);
        assertThat(achat.getFournisseur()).isEqualTo(PREFIXE + "Senchimie");
        assertThatThrownBy(() -> bonEntreeService.creer(entree(TypeEntree.ACHAT_FOURNISSEUR).fournisseurId("inconnu").build()))
                .isInstanceOf(IllegalArgumentException.class);

        ChantierDto chantier = chantierService.creer(ChantierPayload.builder().nom(PREFIXE + "Rénovation")
                .clientId(clientId).client("PIRATE").dateDebut(LocalDate.of(2026, 6, 1)).build());
        assertThat(chantier.getClientId()).isEqualTo(clientId);
        assertThat(chantier.getClient()).isEqualTo(PREFIXE + "Sonatel");
        ChantierDto inchange = chantierService.modifier(chantier.getId(), ChantierPayload.builder()
                .nom(PREFIXE + "Rénovation bis").dateDebut(LocalDate.of(2026, 6, 1)).build());
        assertThat(inchange.getClientId()).as("absent en modification : inchangé").isEqualTo(clientId);
        ChantierDto retire = chantierService.modifier(chantier.getId(), ChantierPayload.builder()
                .nom(PREFIXE + "Rénovation bis").clientId("").dateDebut(LocalDate.of(2026, 6, 1)).build());
        assertThat(retire.getClientId()).isNull();
        assertThat(retire.getClient()).isNull();

        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(clientId)), new Update().set("actif", false), Client.class);
        assertThatThrownBy(() -> bonSortieService.creer(sortieClient(DestinatairePayload.builder()
                .type(TypeDestinataire.CLIENT).clientId(clientId).build())))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("désactivé");
    }

    @Test
    void article_fournisseur_principal_filtres_et_import_par_raison_sociale() throws Exception {
        ProduitDto article = produitService.create(ProduitDto.builder().code(CODE + "P3").libelle("Javel")
                .famille("CONSOMMABLES").unite(UniteStock.L).seuilAlerte(5)
                .fournisseurPrincipalId(fournisseurId).build(), null, null);
        assertThat(article.getFournisseurPrincipalId()).isEqualTo(fournisseurId);
        assertThat(article.getFournisseurPrincipal()).isEqualTo(PREFIXE + "Senchimie");

        assertThat(produitService.list(0, 50, null, null, null, fournisseurId, null, null, null).content())
                .extracting(ProduitDto::getId).containsExactly(article.getId());
        List<SuggestionApproDto> suggestions = approvisionnement.suggestions(3, null, null, fournisseurId, null);
        assertThat(suggestions).extracting(SuggestionApproDto::getProduitId).containsExactly(article.getId());
        assertThat(suggestions.get(0).getFournisseurPrincipalId()).isEqualTo(fournisseurId);

        ProduitBulkResponse refuse = produitService.importBulk(ProduitBulkRequest.builder().produits(List.of(
                ligne(1, CODE + "I1", " tiersstock IT  SENCHIMIE "),
                ligne(2, CODE + "I2", "Fournisseur inconnu"))).build());
        assertThat(refuse.getInserted()).as("tout ou rien").isZero();
        assertThat(refuse.getErrors()).extracting(ProduitBulkResponse.BulkError::getField).containsExactly("fournisseurPrincipal");

        ProduitBulkResponse importe = produitService.importBulk(ProduitBulkRequest.builder().produits(List.of(
                ligne(1, CODE + "I1", " tiersstock IT  SENCHIMIE "))).build());
        assertThat(importe.getInserted()).isEqualTo(1);
        ProduitStock lu = mongoTemplate.findById(importe.getInsertedIds().get(0), ProduitStock.class);
        assertThat(lu.getFournisseurPrincipalId()).as("rattaché à la seule fiche active").isEqualTo(fournisseurId);
        assertThat(lu.getFournisseurPrincipal()).isEqualTo(PREFIXE + "Senchimie");
    }

    private static ProduitBulkRequest.LigneImport ligne(int numero, String code, String fournisseur) {
        return ProduitBulkRequest.LigneImport.builder().numeroLigne(numero).code(code).libelle("Article " + code)
                .famille("CONSOMMABLES").unite(UniteStock.PIECE).seuilAlerte(1.0).prixUnitaire(100L)
                .fournisseurPrincipal(fournisseur).build();
    }
}
