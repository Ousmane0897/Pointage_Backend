package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.MagasinDto;
import com.example.Pointage_Cleanic.config.AuthentificationTest;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.stockv2.Magasin;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.migrations.MagasinsDepartMigration;
import org.bson.Document;
import org.bson.types.ObjectId;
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
 * Référentiel des magasins (lot 1 / 1e, critère 8) : MAG-CENTRAL et MAG-ATELIER au départ ;
 * magasin DEPORTE refusé sans site, site refusé pour un autre type ; code unique ; désactivation.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MagasinsIT extends MongoTestContainer {

    @Autowired private MagasinService service;
    @Autowired private MagasinsDepartMigration depart;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    void preparer() {
        mongoTemplate.remove(new Query(), Magasin.class);
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("code", "SITE-MAG"));
        AuthentificationTest.connecterSuperAdmin(mongoTemplate);
    }

    @AfterEach
    void finir() {
        mongoTemplate.remove(new Query(), Magasin.class);
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("code", "SITE-MAG"));
        AuthentificationTest.deconnecter();
    }

    @Test
    void magasins_de_depart_crees_une_fois() {
        depart.executer();
        depart.executer();

        assertThat(service.lister(true, null)).extracting(MagasinDto::getCode).containsExactly("MAG-ATELIER", "MAG-CENTRAL");
        assertThat(service.lister(null, "CENTRAL")).singleElement()
                .satisfies(m -> assertThat(m.getTypeLibelle()).isEqualTo("Magasin central"));
    }

    @Test
    void deporte_exige_un_site_et_seul_le_deporte_en_porte_un() {
        String site = site();
        assertThatThrownBy(() -> service.creer(dto("MAG-D1", "DEPORTE", null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("siteId");
        assertThatThrownBy(() -> service.creer(dto("MAG-D2", "DEPORTE", "inconnu")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Site introuvable");
        assertThatThrownBy(() -> service.creer(dto("MAG-C2", "CENTRAL", site)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("déporté");
        assertThatThrownBy(() -> service.creer(dto("MAG-X", "ENTREPOT", null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Type");

        MagasinDto deporte = service.creer(dto("MAG-D3", "DEPORTE", site));
        assertThat(deporte.getSiteNom()).isEqualTo("Site déporté");
        assertThat(mongoTemplate.findById(deporte.getId(), Magasin.class).getCreePar()).isNotBlank();
        assertThatThrownBy(() -> service.creer(dto("MAG-D3", "ATELIER", null))).isInstanceOf(StockConflitException.class);
    }

    @Test
    void desactivation_motivee() {
        MagasinDto m = service.creer(dto("MAG-A2", "ATELIER", null));
        assertThatThrownBy(() -> service.desactiver(m.getId(), "non")).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.desactiver(m.getId(), "Atelier fermé définitivement").isActif()).isFalse();
        assertThat(service.lister(true, null)).extracting(MagasinDto::getCode).doesNotContain("MAG-A2");
        assertThat(service.reactiver(m.getId()).isActif()).isTrue();
    }

    private static MagasinDto dto(String code, String type, String siteId) {
        return MagasinDto.builder().code(code).libelle("Magasin " + code).type(type).siteId(siteId).build();
    }

    private String site() {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("_id", id).append("code", "SITE-MAG")
                .append("nom", "Site déporté").append("actif", true));
        return id.toHexString();
    }
}
