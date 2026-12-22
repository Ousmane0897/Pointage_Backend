package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementTiersRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementTiersRequest.Action;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import com.example.Pointage_Cleanic.services.tiers.RapprochementTiersService;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migration 0049 (reprise des clients, lot 1 / 1f) sur des jeux construits : sites, bons de sortie
 * CLIENT et chantiers ; une fiche par valeur normalisée, {@code raisonSocialeOrigine} du site,
 * instantanés des bons et chantiers, sites actifs sans client comptés, fichier de décisions par
 * code, fusion refusée pour une fiche sous contrat, texte ambigu tranché à l'écran, rejeu sans effet.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationClientsIT extends MongoTestContainer {

    private static final LocalDate LE = LocalDate.of(2026, 12, 18);
    private static final String SITES = "sites_clients";
    private static final String BONS = "stockv2_bons_sortie";
    private static final String CHANTIERS = "stockv2_chantiers";

    @Autowired private ClientsRepriseMigration migration;
    @Autowired private RapprochementTiersService rapprochements;
    @Autowired private MongoTemplate mongoTemplate;
    @Autowired private ExecuteurTransactionnel executeur;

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
        for (String c : List.of(Client.COLLECTION, ContratClient.COLLECTION, SITES, BONS, CHANTIERS)) {
            mongoTemplate.getCollection(c).deleteMany(new Document());
        }
        mongoTemplate.getCollection(CodesTiers.COLLECTION).deleteMany(new Document("_id", CodesTiers.CLIENT));
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.CLIENT_TEXTE)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(ClientsRepriseMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void sites_bons_et_chantiers_rattaches_textes_gardes_et_rejeu_sans_effet() {
        String site = site("Sonatel SA", true);
        String site2 = site("SONATEL SA", true);
        String sansRaison = site(null, true);
        site(null, false);
        String bon = bon("CLIENT", "sonatel sa");
        String don = bon("DON", "Sonatel SA");
        String chantier = document(CHANTIERS, new Document("client", "Port autonome"));

        migration.executer(Map.of());

        Client sonatel = fiche("sonatel sa");
        assertThat(sonatel.getCode()).isEqualTo("CLI-0002");
        assertThat(sonatel.getStatut().name()).isEqualTo("CLIENT");
        assertThat(sonatel.getRaisonSociale()).as("à égalité, la première dans l'ordre").isEqualTo("SONATEL SA");
        Client port = fiche("port autonome");
        assertThat(port.getCode()).isEqualTo("CLI-0001");
        assertThat(mongoTemplate.findAll(Client.class)).hasSize(2);

        Document s = lire(SITES, site);
        assertThat(s.getString("clientId")).isEqualTo(sonatel.getId());
        assertThat(s.getString("raisonSocialeOrigine")).isEqualTo("Sonatel SA");
        assertThat(s.getString("raisonSociale")).as("lue dans la fiche").isEqualTo("SONATEL SA");
        Document s2 = lire(SITES, site2);
        assertThat(s2.getString("clientId")).isEqualTo(sonatel.getId());
        assertThat(s2.getString("raisonSocialeOrigine")).isEqualTo("SONATEL SA");
        assertThat(lire(SITES, sansRaison)).doesNotContainKey("clientId");

        Document b = lire(BONS, bon);
        assertThat(b.get("destinataire", Document.class).getString("clientId")).isEqualTo(sonatel.getId());
        assertThat(b.get("destinataire", Document.class).getString("clientNom")).as("instantané gardé").isEqualTo("sonatel sa");
        assertThat(lire(BONS, don).get("destinataire", Document.class)).as("un don n'est pas un client").doesNotContainKey("clientId");
        Document ch = lire(CHANTIERS, chantier);
        assertThat(ch.getString("clientId")).isEqualTo(port.getId());
        assertThat(ch.getString("client")).isEqualTo("Port autonome");

        Document r = rapport();
        Document comptages = r.get("comptages", Document.class);
        assertThat(comptages.getInteger("sitesSansClient")).as("site actif sans raison sociale").isEqualTo(1);
        assertThat(comptages.getInteger("rattachesSites")).isEqualTo(2);
        assertThat(comptages.getInteger("rattachesBonsSortie")).isEqualTo(1);
        assertThat(comptages.getInteger("rattachesChantiers")).isEqualTo(1);
        assertThat(r.toJson()).doesNotContainIgnoringCase("sonatel").doesNotContainIgnoringCase("port autonome");

        migration.executer(Map.of());
        assertThat(mongoTemplate.findAll(Client.class)).as("rejeu : aucune fiche de plus").hasSize(2);
        assertThat(lire(SITES, site).getString("raisonSocialeOrigine")).isEqualTo("Sonatel SA");
        assertThat(lire(SITES, site2).getString("raisonSocialeOrigine")).as("jamais réécrit").isEqualTo("SONATEL SA");
    }

    @Test
    void fichier_de_decisions_par_code_puis_plus_aucun_cas() {
        site("Total Sénégal", true);
        site("Total Sénégal", true);
        String proche = site("Total Senegal SA", true);
        site("Orange", true);
        site("Orange", true);
        String autre = site("Oranje", true);
        migration.executer(Map.of());
        Client total = fiche("total senegal");
        Client totalSa = fiche("total senegal sa");
        Client oranje = fiche("oranje");
        assertThat(cas(totalSa.getId()).getMotif()).isEqualTo(RepriseTiers.TIERS_PROCHE);
        assertThat(cas(oranje.getId()).getCandidatsIds()).containsExactly(fiche("orange").getId());

        migration.executer(Map.of(
                totalSa.getCode(), new DecisionsMigration.Decision(totalSa.getCode(), DecisionsMigration.Action.LIER,
                        total.getCode(), "commercial", LE),
                oranje.getCode(), new DecisionsMigration.Decision(oranje.getCode(), DecisionsMigration.Action.IGNORER,
                        null, "commercial", LE)));

        assertThat(lire(SITES, proche).getString("clientId")).isEqualTo(total.getId());
        assertThat(lire(SITES, proche).getString("raisonSociale")).isEqualTo("Total Sénégal");
        assertThat(mongoTemplate.findById(totalSa.getId(), Client.class).isActif()).isFalse();
        assertThat(lire(SITES, autre).getString("clientId")).isEqualTo(oranje.getId());
        assertThat(mongoTemplate.count(new Query(Criteria.where("nature").is(NatureRapprochement.CLIENT_TEXTE)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)).isZero();

        assertThatThrownBy(() -> migration.executer(Map.of("x",
                new DecisionsMigration.Decision("x", DecisionsMigration.Action.CREER, null, "commercial", LE))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void une_fiche_sous_contrat_ne_se_fusionne_pas() {
        site("Ciments du Sahel", true);
        site("Ciments du Sahel", true);
        site("Ciment du Sahel", true);
        migration.executer(Map.of());
        Client gardee = fiche("ciments du sahel");
        Client proche = fiche("ciment du sahel");
        mongoTemplate.insert(ContratClient.builder().clientId(proche.getId()).build());

        Rapprochement cas = cas(proche.getId());
        assertThatThrownBy(() -> rapprochements.decider(NatureRapprochement.CLIENT_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(Action.LIER, gardee.getId(), "Même client, faute de frappe", null)))
                .isInstanceOf(ReferentielTiersException.class)
                .extracting("code").isEqualTo("TIERS_UTILISE");
        assertThat(cas(proche.getId()).getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);
        assertThat(mongoTemplate.findById(proche.getId(), Client.class).isActif()).isTrue();

        assertThatThrownBy(() -> rapprochements.decider(NatureRapprochement.CLIENT_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(Action.LIER, proche.getId(), "Fusion avec elle-même", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rapprochements.decider(NatureRapprochement.FOURNISSEUR_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(Action.DISTINCTS, null, "Mauvais écran de décision", null)))
                .as("un cas client ne se tranche pas à l'écran des fournisseurs")
                .hasMessageContaining("introuvable");
    }

    /**
     * ExecuteurTransactionnel : la fusion (écritures brutes de la migration rejouée) suit la
     * transaction de la décision ; un échec avant le commit ne laisse rien, ni fusion, ni décision, ni audit.
     */
    @Test
    void la_fusion_est_dans_la_transaction_de_la_decision() {
        String s1 = site("Senelec", true);
        site("Senelec", true);
        String proche = site("Senelek", true);
        String bon = bon("CLIENT", "Senelek");
        migration.executer(Map.of());
        Client gardee = fiche("senelec");
        Client fusionnee = fiche("senelek");
        Rapprochement cas = cas(fusionnee.getId());
        long audits = mongoTemplate.count(new Query(), EntreeAudit.class);

        assertThatThrownBy(() -> executeur.executer(() -> {
            Rapprochement r = mongoTemplate.findById(cas.getId(), Rapprochement.class);
            r.setStatut(StatutRapprochement.TRAITE);
            r.setDecision(Rapprochement.Decision.builder().action("LIER").cibleId(gardee.getId()).motif("essai").build());
            mongoTemplate.save(r);
            migration.rejouer();
            assertThat(lire(SITES, proche).getString("clientId")).as("fusion vue dans la transaction").isEqualTo(gardee.getId());
            throw new IllegalStateException("échec avant le commit");
        })).hasMessageContaining("échec avant le commit");

        assertThat(lire(SITES, proche).getString("clientId")).as("annulé").isEqualTo(fusionnee.getId());
        assertThat(lire(BONS, bon).get("destinataire", Document.class).getString("clientId")).isEqualTo(fusionnee.getId());
        assertThat(mongoTemplate.findById(fusionnee.getId(), Client.class).isActif()).isTrue();
        assertThat(cas(fusionnee.getId()).getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);
        assertThat(mongoTemplate.count(new Query(), EntreeAudit.class)).isEqualTo(audits);
        assertThat(lire(SITES, s1).getString("clientId")).isEqualTo(gardee.getId());

        rapprochements.decider(NatureRapprochement.CLIENT_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(Action.LIER, gardee.getId(), "Même client, faute de frappe", null));
        assertThat(lire(SITES, proche).getString("clientId")).isEqualTo(gardee.getId());
        assertThat(lire(SITES, proche).getString("raisonSociale")).isEqualTo("Senelec");
        assertThat(mongoTemplate.count(new Query(Criteria.where("objetId").in(proche, bon, fusionnee.getId())
                .and("objetType").in("SITE_CLIENT", "BonSortie", "CLIENT")), EntreeAudit.class))
                .as("site, bon et fiche tracés").isEqualTo(3);
    }

    @Test
    void base_deja_migree_aucun_rapport_meme_avec_un_site_sans_client() {
        site(null, true);
        migration.executer(Map.of());
        assertThat(rapport()).as("rien à reprendre : aucune écriture").isNull();
    }

    @Test
    void texte_porte_par_deux_fiches_tranche_a_l_ecran() {
        String a = fiche("Eiffage", "CLI-M-1");
        fiche("EIFFAGE", "CLI-M-2");
        String bon = bon("CLIENT", "Eiffage");
        migration.executer(Map.of());

        assertThat(lire(BONS, bon).get("destinataire", Document.class)).doesNotContainKey("clientId");
        Rapprochement cas = mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.CLIENT_TEXTE)
                .and("objetId").is(bon)), Rapprochement.class);
        assertThat(cas.getMotif()).isEqualTo(RepriseTiers.TIERS_AMBIGU);
        assertThat(cas.getCandidatsIds()).hasSize(2);
        var dto = rapprochements.lire(NatureRapprochement.CLIENT_TEXTE, cas.getId());
        assertThat(dto.objet().libelle()).isEqualTo("Eiffage");
        assertThat(dto.candidats()).hasSize(2);

        assertThatThrownBy(() -> rapprochements.decider(NatureRapprochement.CLIENT_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(Action.DISTINCTS, null, "Aucune des deux fiches", null)))
                .isInstanceOf(IllegalArgumentException.class);
        rapprochements.decider(NatureRapprochement.CLIENT_TEXTE, cas.getId(),
                new DecisionRapprochementTiersRequest(Action.LIER, a, "La fiche du siège social", null));
        assertThat(lire(BONS, bon).get("destinataire", Document.class).getString("clientId")).isEqualTo(a);
    }

    // ------------------------------------------------------------------ outils

    private String site(String raisonSociale, boolean actif) {
        Document d = new Document("nom", "Site").append("actif", actif);
        if (raisonSociale != null) {
            d.append("raisonSociale", raisonSociale);
        }
        return document(SITES, d);
    }

    private String bon(String type, String nom) {
        return document(BONS, new Document("destinataire", new Document("type", type).append("clientNom", nom)));
    }

    private String document(String collection, Document d) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(collection).insertOne(d.append("_id", id));
        return id.toHexString();
    }

    private String fiche(String raisonSociale, String code) {
        return mongoTemplate.insert(Client.builder().code(code).raisonSociale(raisonSociale)
                .raisonSocialeNormalisee("eiffage").actif(true).build()).getId();
    }

    private Document lire(String collection, String id) {
        return mongoTemplate.getCollection(collection).find(new Document("_id", new ObjectId(id))).first();
    }

    private Client fiche(String normalisee) {
        return mongoTemplate.findOne(new Query(Criteria.where("raisonSocialeNormalisee").is(normalisee)), Client.class);
    }

    private Rapprochement cas(String objetId) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.CLIENT_TEXTE)
                .and("objetId").is(objetId)), Rapprochement.class);
    }

    private Document rapport() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", ClientsRepriseMigration.ID)).first();
    }
}
