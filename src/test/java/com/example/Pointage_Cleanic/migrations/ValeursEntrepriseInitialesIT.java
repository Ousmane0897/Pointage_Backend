package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Entreprise;
import com.example.Pointage_Cleanic.services.parametres.IdentiteEntreprise;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration 0022 (lot 1 / 1c, D16) : les valeurs des anciens gabarits de mail deviennent les
 * paramètres {@code entreprise.*} ; le pied de page des e-mails est identique ; rejeu sans effet.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class ValeursEntrepriseInitialesIT extends MongoTestContainer {

    @Autowired private ValeursEntrepriseInitiales migration;
    @Autowired private ParametreService parametres;
    @Autowired private IdentiteEntreprise identite;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    void sansIdentite() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").regex("^entreprise\\.")), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(ValeursEntrepriseInitiales.ID)),
                "migration_rapports");
        ValeursEntrepriseInitiales.VALEURS.keySet().forEach(parametres::invalider);
    }

    @Test
    void valeurs_reprises_et_pied_de_page_identique() {
        assertThat(identite.finMailHtml()).doesNotContain("support@");

        migration.executer();

        ValeursEntrepriseInitiales.VALEURS.forEach((cle, valeur) -> {
            assertThat(parametres.texteA(cle, parametres.aujourdhui())).as(cle).isEqualTo(valeur);
            assertThat(parametres.versions(cle)).singleElement()
                    .satisfies(v -> assertThat(v.origine()).isEqualTo(OrigineVersion.MIGRATION));
        });
        assertThat(parametres.texteA(Entreprise.NINEA, parametres.aujourdhui())).isEmpty();
        assertThat(identite.raisonSociale()).isEqualTo("Cleanic Sénégal");
        assertThat(identite.finMailHtml()).contains(
                "L&#39;équipe Technique Cleanic Sénégal",
                "Cleanic Sénégal • Solutions Digitales<br>",
                "Dakar, Sénégal<br>",
                "📧 support@cleanicsenegal.com<br>",
                "🌐 <a href=\"https://cleanicsenegal.com\" style=\"color:#1B74E4;\">cleanicsenegal.com</a>");

        migration.executer();
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").regex("^entreprise\\.")), Parametre.class))
                .isEqualTo(ValeursEntrepriseInitiales.VALEURS.size());
        assertThat(mongoTemplate.count(Query.query(Criteria.where("migrationId").is(ValeursEntrepriseInitiales.ID)),
                "migration_rapports")).isEqualTo(1);
    }
}
