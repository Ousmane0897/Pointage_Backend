package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.EmployeAlreadyExistsException;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.rh.DossierEmployeService;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code DoublonsDossiersIT} du plan (lot 1 / 1d, B4) : migration 0031 sur un jeu construit
 * (téléphones à normaliser, illisible, en double ; doublons de matricule, de code agent, de nom et
 * date de naissance), sans aucune fusion ; décision « fiches distinctes » ; rejeu sans effet ; puis
 * le téléphone à l'écriture d'une fiche (normalisé, refusé s'il est illisible ou déjà pris).
 *
 * <p>Rapport produit sur le jeu : {@code build/rapports-1d/migration-0031.txt}.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class DoublonsDossiersIT extends MongoTestContainer {

    private static final String DOSSIERS = "dossiers_employes";

    @Autowired
    private DossiersNormalisationMigration migration;
    @Autowired
    private DossierEmployeService service;
    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void preparer() {
        mongoTemplate.getCollection(DOSSIERS).drop();
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(DossiersNormalisationMigration.ID)), RapportMigration.COLLECTION);
    }

    private void fiche(String id, String matricule, String agentId, String nom, String prenom, LocalDate naissance, String telephone) {
        Document d = new Document("_id", id).append("matricule", matricule).append("agentId", agentId)
                .append("nom", nom).append("prenom", prenom);
        if (naissance != null) {
            d.append("dateNaissance", Date.from(naissance.atStartOfDay(ZoneId.of("Africa/Dakar")).toInstant()));
        }
        if (telephone != null) {
            d.append("telephone", telephone);
        }
        mongoTemplate.getCollection(DOSSIERS).insertOne(d);
    }

    private void jeu() {
        LocalDate n = LocalDate.of(1990, 5, 1);
        fiche("f01", "M01", "1001", "Diop", "Awa", n, "77 123 45 67");         // normalisé
        fiche("f02", "M02", "1002", "Ndiaye", "Moussa", null, "+221 70 000 00 01"); // déjà au format, espaces
        fiche("f03", "M03", "1003", "Fall", "Ibra", null, "06 12 34 56 78");       // illisible (France)
        fiche("f04", "M04", "1004", "Sow", "Fatou", null, "00221 76 555 44 33");   // en double avec f05
        fiche("f05", "M05", "1005", "Ba", "Omar", null, "765554433");
        fiche("f06", "M06", "1006", "Diop", "Awa", n, null);                       // homonyme de f01, même naissance
        fiche("f07", "M07", "1007", "Gueye", "Lamine", null, null);
        fiche("f08", "M07", "1008", "Gaye", "Lamine", null, null);                 // matricule en double
        fiche("f09", "M09", "1009", "Kane", "Aïda", null, null);
        fiche("f10", "M10", "1009", "Kane", "Aida", null, null);                   // code agent en double
    }

    @Test
    void normalise_signale_sans_fusionner_et_rejeu_sans_effet() throws Exception {
        jeu();
        migration.executer(Map.of());

        assertThat(telephone("f01")).isEqualTo("+221771234567");
        assertThat(telephone("f02")).isEqualTo("+221700000001");
        assertThat(telephone("f03")).isNull();
        assertThat(doc("f03").getString("telephoneOrigine")).isEqualTo("06 12 34 56 78");
        assertThat(telephone("f04")).isNull();
        assertThat(telephone("f05")).isNull();
        assertThat(doc("f04").getString("telephoneOrigine")).isEqualTo("00221 76 555 44 33");
        assertThat(doc("f05").getString("telephoneOrigine")).isEqualTo("765554433");
        assertThat(mongoTemplate.getCollection(DOSSIERS).countDocuments()).as("aucune fusion").isEqualTo(10);
        assertThat(doc("f01").getLong("version")).isZero();

        Document rapport = dernierRapport();
        Map<String, Integer> parMotif = new TreeMap<>();
        rapport.get("parMotif", Document.class).forEach((k, v) -> parMotif.put(k, (Integer) v));
        assertThat(parMotif).containsExactlyInAnyOrderEntriesOf(Map.of(
                "TELEPHONE_NON_NORMALISABLE", 1, "TELEPHONE_EN_DOUBLE", 1,
                "DOUBLON_MATRICULE", 1, "DOUBLON_AGENT_ID", 1, "DOUBLON_NOM_NAISSANCE", 1));
        Document comptages = rapport.get("comptages", Document.class);
        assertThat(comptages.getInteger("telephonesNormalises")).isEqualTo(2);
        assertThat(comptages.getInteger("telephonesRetiresDoublon")).isEqualTo(2);
        assertThat(rapport.toJson()).as("aucune valeur personnelle au rapport")
                .doesNotContain("Diop", "765554433", "06 12 34 56 78", "M07");

        List<Rapprochement> cas = mongoTemplate.findAll(Rapprochement.class);
        assertThat(cas).hasSize(4).allMatch(r -> r.getNature() == NatureRapprochement.DOUBLON_FICHE
                && r.getStatut() == StatutRapprochement.A_TRAITER);
        assertThat(cas).extracting(Rapprochement::getObjetId).containsExactlyInAnyOrder(
                "TELEPHONE_EN_DOUBLE:f04", "DOUBLON_MATRICULE:f07", "DOUBLON_AGENT_ID:f09", "DOUBLON_NOM_NAISSANCE:f01");

        Files.createDirectories(Path.of("build/rapports-1d"));
        Files.writeString(Path.of("build/rapports-1d/migration-0031.txt"), "Migration 0031 sur le jeu de DoublonsDossiersIT\n"
                + "comptages : " + comptages.toJson() + "\nparMotif : " + parMotif + "\n");

        // Décision « fiches distinctes » (fichier) pour l'homonyme : le cas se clôt.
        migration.executer(Map.of("DOUBLON_NOM_NAISSANCE:f01", new DecisionsMigration.Decision(
                "DOUBLON_NOM_NAISSANCE:f01", DecisionsMigration.Action.IGNORER, null, "rh", LocalDate.of(2026, 12, 9))));
        assertThat(mongoTemplate.findOne(new Query(Criteria.where("objetId").is("DOUBLON_NOM_NAISSANCE:f01")), Rapprochement.class)
                .getStatut()).isEqualTo(StatutRapprochement.TRAITE);

        // Rejeu : aucune fiche ne change.
        List<Document> avant = mongoTemplate.findAll(Document.class, DOSSIERS);
        migration.executer(Map.of());
        assertThat(mongoTemplate.findAll(Document.class, DOSSIERS)).isEqualTo(avant);
    }

    @Test
    void base_sans_doublon_deja_migree_aucune_ecriture() {
        fiche("g1", "G1", "2001", "Seck", "Mame", null, "+221771111111");
        migration.executer(Map.of());
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(DossiersNormalisationMigration.ID)), RapportMigration.COLLECTION);
        migration.executer(Map.of());
        assertThat(dernierRapport()).isNull();
    }

    @Test
    void telephone_normalise_a_l_ecriture_refuse_s_il_est_illisible_ou_deja_pris() throws Exception {
        DossierEmployeDto dto = dto("T-1", "3001", "77 222 33 44");
        DossierEmployeDto cree = service.create(dto, null);
        assertThat(cree.getTelephone()).isEqualTo("+221772223344");
        assertThat(mongoTemplate.findById(cree.getId(), DossierEmploye.class).getVersion()).isZero();

        assertThatThrownBy(() -> service.create(dto("T-2", "3002", "+33 6 12 34 56 78"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Téléphone invalide");
        assertThatThrownBy(() -> service.create(dto("T-3", "3003", "772223344"), null))
                .isInstanceOf(EmployeAlreadyExistsException.class);

        // La fiche elle-même peut garder son numéro à la mise à jour.
        DossierEmployeDto maj = dto("T-1", "3001", "+221 77 222 33 44");
        assertThat(service.update(cree.getId(), maj, null).getTelephone()).isEqualTo("+221772223344");
    }

    private static DossierEmployeDto dto(String matricule, String agentId, String telephone) {
        DossierEmployeDto d = new DossierEmployeDto();
        d.setMatricule(matricule);
        d.setAgentId(agentId);
        d.setNom("Essai");
        d.setPrenom("Téléphone");
        d.setStatut(StatutDossierEmploye.ACTIF);
        d.setTelephone(telephone);
        return d;
    }

    private Document doc(String id) {
        return mongoTemplate.findById(id, Document.class, DOSSIERS);
    }

    private String telephone(String id) {
        return doc(id).getString("telephone");
    }

    private Document dernierRapport() {
        return mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(DossiersNormalisationMigration.ID))
                .with(Sort.by(Sort.Direction.DESC, "le")), Document.class, RapportMigration.COLLECTION);
    }
}
