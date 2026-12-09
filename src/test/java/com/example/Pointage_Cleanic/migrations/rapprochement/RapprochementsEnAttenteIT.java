package com.example.Pointage_Cleanic.migrations.rapprochement;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class RapprochementsEnAttenteIT extends MongoTestContainer {

    @Autowired
    private RapprochementsEnAttente attente;
    @Autowired
    private RapportMigration rapport;
    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void vider() {
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is("essai-b1")), RapportMigration.COLLECTION);
    }

    @Test
    void signaler_est_rejouable_et_ne_rouvre_pas_un_cas_tranche() {
        assertThat(attente.signaler(NatureRapprochement.COMPTE, "m1", "comptes", "c1", "AUCUNE_FICHE", List.of())).isTrue();
        assertThat(attente.signaler(NatureRapprochement.COMPTE, "m1", "comptes", "c1", "FICHES_MULTIPLES",
                List.of("f1", "f2"))).isTrue();

        List<Rapprochement> tous = mongoTemplate.findAll(Rapprochement.class);
        assertThat(tous).hasSize(1);
        assertThat(tous.get(0).getMotif()).isEqualTo("FICHES_MULTIPLES");
        assertThat(tous.get(0).getCandidatsIds()).containsExactly("f1", "f2");
        assertThat(tous.get(0).getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);

        Rapprochement.Decision d = Rapprochement.Decision.builder().action("LIER").cibleId("f2").motif("vu avec la RH").build();
        attente.clore(NatureRapprochement.COMPTE, "comptes", "c1", d);
        assertThat(attente.decision(NatureRapprochement.COMPTE, "comptes", "c1").getCibleId()).isEqualTo("f2");

        assertThat(attente.signaler(NatureRapprochement.COMPTE, "m1", "comptes", "c1", "AUCUNE_FICHE", List.of())).isFalse();
        Rapprochement apres = mongoTemplate.findAll(Rapprochement.class).get(0);
        assertThat(apres.getStatut()).isEqualTo(StatutRapprochement.TRAITE);
        assertThat(apres.getMotif()).isEqualTo("FICHES_MULTIPLES");
    }

    @Test
    void meme_objet_de_nature_differente_est_un_autre_cas() {
        attente.signaler(NatureRapprochement.COMPTE, "m1", "comptes", "x", "AUCUNE_FICHE", List.of());
        attente.signaler(NatureRapprochement.DOUBLON_FICHE, "m2", "dossiers_employes", "x", "TELEPHONE_EN_DOUBLE", List.of("y"));
        assertThat(mongoTemplate.findAll(Rapprochement.class)).hasSize(2);
    }

    @Test
    void rapport_comptages_par_motif_et_rejets_sans_donnee_personnelle() {
        RapportMigration.Contenu c = new RapportMigration.Contenu()
                .compter("lus").compter("lus").fixer("lies", 1)
                .rejeter(new RapportMigration.Rejet("comptes", "c1", "AUCUNE_FICHE", null))
                .rejeter(new RapportMigration.Rejet("comptes", "c2", "AUCUNE_FICHE", null))
                .rejeter(new RapportMigration.Rejet("comptes", "c3", "FICHES_MULTIPLES", List.of("f1", "f2")))
                .remarquer("compte " + Normalisation.masquerEmail("awa.ba@exemple.sn"));
        rapport.ecrire("essai-b1", c);

        Document d = mongoTemplate.findOne(new Query(Criteria.where("migrationId").is("essai-b1")), Document.class,
                RapportMigration.COLLECTION);
        assertThat(d.get("comptages", Document.class)).containsEntry("lus", 2).containsEntry("lies", 1);
        assertThat(d.get("parMotif", Document.class)).containsEntry("AUCUNE_FICHE", 2).containsEntry("FICHES_MULTIPLES", 1);
        assertThat(d.getList("rejets", Document.class)).hasSize(3);
        assertThat(d.toJson()).doesNotContain("awa.ba");
    }
}
