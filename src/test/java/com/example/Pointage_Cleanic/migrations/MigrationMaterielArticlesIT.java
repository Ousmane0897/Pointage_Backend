package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.Enum.terrain.StatutMateriel;
import com.example.Pointage_Cleanic.Enum.terrain.TypeEvenementMateriel;
import com.example.Pointage_Cleanic.exception.TerrainConflitException;
import com.example.Pointage_Cleanic.Enum.terrain.TypeMateriel;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.terrain.EvenementMateriel;
import com.example.Pointage_Cleanic.entities.terrain.MaintenanceProgrammee;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
import com.example.Pointage_Cleanic.exception.ReferentielArticleException;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.terrain.MaterielService;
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

import static com.example.Pointage_Cleanic.migrations.MaterielArticlesMigration.COLLECTION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migration 0045 (parc matériel, lot 1 / 1e) et règles de l'unité liée (critère 7, écart E1
 * corrigé le 14/12) : regroupement proposé sans rien poser, décisions par groupe ; une unité
 * ancienne sans article reste utilisable (affecter, panne, maintenance, maintenance programmée),
 * seule la modification de sa fiche est refusée (422 {@code ARTICLE_REQUIS}) ; création sans
 * article refusée.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationMaterielArticlesIT extends MongoTestContainer {

    private static final LocalDate LE = LocalDate.of(2026, 12, 15);

    @Autowired private MaterielArticlesMigration migration;
    @Autowired private MaterielService service;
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
        mongoTemplate.getCollection(COLLECTION).deleteMany(new Document());
        mongoTemplate.remove(new Query(), EvenementMateriel.class);
        mongoTemplate.remove(new Query(), MaintenanceProgrammee.class);
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("code", "SITE-MAT"));
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_MATERIEL)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(MaterielArticlesMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void groupes_proposes_sans_rien_poser_puis_decisions() {
        String m1 = unite("MONO-1", "Monobrosse 43 cm", TypeMateriel.MONOBROSSE);
        String m2 = unite("MONO-2", "MONOBROSSE 43 CM", TypeMateriel.MONOBROSSE);
        String a1 = unite("ASP-1", "Aspirateur eau et poussière", TypeMateriel.ASPIRATEUR);
        String autolaveuse = article("AUT-01", "Autolaveuse", "MATERIEL");
        article("MAT-MONOBROSSE", "Déjà pris", "MATERIEL");

        migration.executer(Map.of());

        assertThat(mongoTemplate.getCollection(COLLECTION).countDocuments(new Document("articleId",
                new Document("$exists", true)))).as("rien d'automatique").isZero();
        String cleMono = MaterielArticlesMigration.cleGroupe("MONOBROSSE", "Monobrosse 43 cm");
        String cleAsp = MaterielArticlesMigration.cleGroupe("ASPIRATEUR", "Aspirateur eau et poussière");
        Rapprochement groupe = cas(cleMono);
        assertThat(groupe.getMotif()).isEqualTo(MaterielArticlesMigration.A_REGROUPER);
        assertThat(groupe.getCandidatsIds()).containsExactlyInAnyOrder(m1, m2);
        assertThat(cas(cleAsp).getCandidatsIds()).containsExactly(a1);

        migration.executer(Map.of(
                cleMono, new DecisionsMigration.Decision(cleMono, Action.CREER, null, "exploitation", LE),
                cleAsp, new DecisionsMigration.Decision(cleAsp, Action.LIER, autolaveuse, "exploitation", LE)));

        String cree = articleDe(m1);
        assertThat(articleDe(m2)).isEqualTo(cree);
        ProduitStock article = mongoTemplate.findById(cree, ProduitStock.class);
        assertThat(article.getCode()).as("MAT- + type, suffixé s'il est pris").isEqualTo("MAT-MONOBROSSE-2");
        assertThat(article.getFamille()).isEqualTo("MATERIEL");
        assertThat(article.getLibelle()).isEqualTo("Monobrosse 43 cm");
        assertThat(articleDe(a1)).isEqualTo(autolaveuse);
        assertThat(mongoTemplate.count(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_MATERIEL)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class)).isZero();

        long articles = mongoTemplate.count(new Query(), ProduitStock.class);
        migration.executer(Map.of());
        assertThat(mongoTemplate.count(new Query(), ProduitStock.class)).as("rejeu").isEqualTo(articles);
    }

    @Test
    void unite_sans_article_utilisable_mais_fiche_non_modifiable() {
        String id = unite("MONO-1", "Monobrosse", TypeMateriel.MONOBROSSE);
        String site = site();

        // Opérations courantes : possibles (E1 corrigé le 14/12).
        assertThat(service.affecter(id, site, "Mise à disposition").getSiteAffecteId()).isEqualTo(site);
        assertThat(service.panne(id, "Brosse cassée")).isNotNull();
        assertThat(service.maintenance(id, EvenementMateriel.builder().description("Brosse changée").build())).isNotNull();
        assertThat(service.creerMaintenance(MaintenanceProgrammee.builder().materielId(id)
                .dateProgrammee(LocalDate.now().plusDays(7)).build()).getMaterielNom()).isEqualTo("Monobrosse");

        // Modification de la fiche : 422 ARTICLE_REQUIS.
        Materiel patch = service.getById(id);
        patch.setObservations("Révisée");
        assertThatThrownBy(() -> service.update(id, patch))
                .isInstanceOf(ReferentielArticleException.class)
                .extracting("code").isEqualTo("ARTICLE_REQUIS");

        // Avec un article MATERIEL : acceptée.
        patch.setArticleId(article("MONO", "Monobrosse", "MATERIEL"));
        assertThat(service.update(id, patch).getObservations()).isEqualTo("Révisée");
    }

    @Test
    void creation_sans_article_ou_hors_famille_refusee_et_mise_hors_service() {
        String gants = article("GAN", "Gants", "EPI_TENUES");
        assertThatThrownBy(() -> service.create(Materiel.builder().code("N-1").nom("Neuf").build()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("articleId");
        assertThatThrownBy(() -> service.create(Materiel.builder().code("N-2").nom("Neuf").articleId(gants).build()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("matériel");

        Materiel cree = service.create(Materiel.builder().code("N-3").nom("Neuf")
                .articleId(article("TON", "Tondeuse", "MATERIEL")).build());
        assertThat(cree.getStatut()).isEqualTo(StatutMateriel.EN_SERVICE);
        assertThatThrownBy(() -> service.desactiver(cree.getId(), "court")).isInstanceOf(IllegalArgumentException.class);
        Materiel reforme = service.desactiver(cree.getId(), "Moteur irréparable");
        assertThat(reforme.getStatut()).as("retrait du parc, distinct de HORS_SERVICE (en panne)")
                .isEqualTo(StatutMateriel.REFORME);
        assertThat(reforme.getMotifDesactivation()).isEqualTo("Moteur irréparable");
        assertThat(service.reactiver(cree.getId()).getStatut()).isEqualTo(StatutMateriel.EN_SERVICE);
        assertThat(service.historique(cree.getId())).extracting(EvenementMateriel::getType)
                .contains(TypeEvenementMateriel.REFORME, TypeEvenementMateriel.RETOUR_AU_PARC);
    }

    @Test
    void unite_reformee_hors_de_la_liste_des_alertes_et_des_operations() {
        String article = article("TON", "Tondeuse", "MATERIEL");
        Materiel garde = service.create(Materiel.builder().code("R-1").nom("Gardée").articleId(article)
                .prochaineMaintenance(LocalDate.now().plusDays(3)).build());
        Materiel retiree = service.create(Materiel.builder().code("R-2").nom("Retirée").articleId(article)
                .prochaineMaintenance(LocalDate.now().plusDays(3)).build());
        service.desactiver(retiree.getId(), "Machine vendue au ferrailleur");
        String site = site();

        assertThat(service.list(0, 50, null, null, null, null).content()).extracting(Materiel::getCode).containsExactly("R-1");
        assertThat(service.list(0, 50, null, null, StatutMateriel.REFORME, null).content())
                .extracting(Materiel::getCode).containsExactly("R-2");
        assertThat(service.alertes()).extracting(a -> a.getMaterielCode()).containsExactly("R-1");

        assertThatThrownBy(() -> service.affecter(retiree.getId(), site, null)).isInstanceOf(TerrainConflitException.class);
        assertThatThrownBy(() -> service.panne(retiree.getId(), "Panne")).isInstanceOf(TerrainConflitException.class);
        assertThatThrownBy(() -> service.maintenance(retiree.getId(), EvenementMateriel.builder().build()))
                .isInstanceOf(TerrainConflitException.class);
        assertThatThrownBy(() -> service.creerMaintenance(MaintenanceProgrammee.builder().materielId(retiree.getId())
                .dateProgrammee(LocalDate.now().plusDays(10)).build())).isInstanceOf(TerrainConflitException.class);
        assertThat(service.update(retiree.getId(), Materiel.builder().code("R-2").nom("Retirée").articleId(article)
                .statut(StatutMateriel.EN_SERVICE).build()).getStatut()).as("ne sort que par /reactiver").isEqualTo(StatutMateriel.REFORME);
        assertThatThrownBy(() -> service.update(garde.getId(), Materiel.builder().code("R-1").nom("Gardée").articleId(article)
                .statut(StatutMateriel.REFORME).build()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("/desactiver");
    }

    // ------------------------------------------------------------------ outils

    private String unite(String code, String nom, TypeMateriel type) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("nom", nom).append("type", type.name()).append("statut", "EN_SERVICE"));
        return id.toHexString();
    }

    private String article(String code, String libelle, String famille) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", id).append("code", code)
                .append("libelle", libelle).append("famille", famille).append("unite", "PIECE")
                .append("actif", true).append("version", 0L));
        return id.toHexString();
    }

    private String site() {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("_id", id).append("code", "SITE-MAT")
                .append("nom", "Site matériel").append("actif", true));
        return id.toHexString();
    }

    private String articleDe(String id) {
        return mongoTemplate.getCollection(COLLECTION).find(new Document("_id", new ObjectId(id))).first()
                .getString("articleId");
    }

    private Rapprochement cas(String cle) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.ARTICLE_MATERIEL)
                .and("objetId").is(cle)), Rapprochement.class);
    }
}
