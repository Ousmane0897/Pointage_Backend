package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rh.TypePaiement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migrations de la paie de 1f sur des jeux construits : 0051 (grille en versions datées, champs de
 * paie de la personne mis de côté dans {@code paieOrigine}) et 0053 (mode de paiement des
 * employés) ; rejeu sans effet, aucune valeur perdue, rapport sans donnée personnelle.
 * La 0052 (décision sur {@code paieOrigine}) est testée ici en B9.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationGrilleIT extends MongoTestContainer {

    private static final String GRILLES = GrilleVersionsMigration.COLLECTION;
    private static final String EMPLOYES = EmployesModePaiementMigration.COLLECTION;
    private static final String BULLETINS = "bulletins_paie";

    @Autowired private GrilleVersionsMigration grilles;
    @Autowired private EmployesModePaiementMigration employes;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(GRILLES).deleteMany(new Document("code", new Document("$regex", "^MGIT-")));
        mongoTemplate.getCollection(EMPLOYES).deleteMany(new Document("matricule", new Document("$regex", "^MGIT-")));
        mongoTemplate.getCollection(BULLETINS).deleteMany(new Document("matricule", new Document("$regex", "^MGIT-")));
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(GrilleVersionsMigration.ID,
                EmployesModePaiementMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void grille_ancienne_en_version_datee_et_paie_mise_de_cote() {
        ObjectId ancienne = new ObjectId();
        mongoTemplate.getCollection(GRILLES).insertOne(new Document("_id", ancienne).append("code", "MGIT-CADRE")
                .append("libelle", "Cadre").append("salaireBase", 450_000L)
                .append("primes", List.of(new Document("libelle", "Transport").append("montant", 25_000L)
                        .append("imposable", true)))
                .append("indemnites", List.of())
                .append("numeroIpres", " IPRES-123 ").append("rib", "SN012 3456").append("banque", "")
                .append("actif", true));
        ObjectId sansPaie = new ObjectId();
        mongoTemplate.getCollection(GRILLES).insertOne(new Document("_id", sansPaie).append("code", "MGIT-AGENT")
                .append("salaireBase", 80_000).append("version", 3L).append("actif", true));

        grilles.executer();

        CategorieProfessionnelle cadre = mongoTemplate.findById(ancienne.toHexString(), CategorieProfessionnelle.class);
        assertThat(cadre.getVersions()).hasSize(1);
        VersionGrille v = cadre.getVersions().get(0);
        assertThat(v.getNumero()).isEqualTo(1);
        assertThat(v.getDateEffet()).isEqualTo(LocalDate.of(2000, 1, 1));
        assertThat(v.getSalaireBase()).isEqualTo(450_000L);
        assertThat(v.getPrimes()).hasSize(1);
        assertThat(v.getPrimes().get(0).getMontant()).isEqualTo(25_000L);
        assertThat(v.getOrigine()).isEqualTo("MIGRATION");
        assertThat(cadre.versionA(LocalDate.of(2026, 12, 1))).containsSame(v);
        assertThat(cadre.getVersion()).isZero();
        assertThat(cadre.getPaieOrigine().getNumeroIpres()).isEqualTo("IPRES-123");
        assertThat(cadre.getPaieOrigine().getRib()).isEqualTo("SN012 3456");
        assertThat(cadre.getPaieOrigine().getBanque()).as("vide : rien à trancher").isNull();
        Document brut = mongoTemplate.getCollection(GRILLES).find(new Document("_id", ancienne)).first();
        assertThat(brut).doesNotContainKeys("salaireBase", "primes", "indemnites", "numeroIpres", "rib", "banque");

        CategorieProfessionnelle agent = mongoTemplate.findById(sansPaie.toHexString(), CategorieProfessionnelle.class);
        assertThat(agent.getVersions().get(0).getSalaireBase()).isEqualTo(80_000L);
        assertThat(agent.getVersion()).as("version existante gardée").isEqualTo(3L);
        assertThat(agent.getPaieOrigine()).isNull();

        Document r = rapport(GrilleVersionsMigration.ID);
        assertThat(r.get("comptages", Document.class).getInteger("grillesVersionnees")).isEqualTo(2);
        assertThat(r.get("comptages", Document.class).getInteger("paieOrigineRib")).isEqualTo(1);
        assertThat(r.toJson()).doesNotContain("SN012").doesNotContain("IPRES-123").doesNotContain("450000");

        long rapports = nombre(GrilleVersionsMigration.ID);
        grilles.executer();
        assertThat(nombre(GrilleVersionsMigration.ID)).as("rejeu sans effet").isEqualTo(rapports);
        assertThat(mongoTemplate.findById(ancienne.toHexString(), CategorieProfessionnelle.class).getVersions()).hasSize(1);
    }

    @Test
    void mode_de_paiement_des_employes_sans_perte() {
        ObjectId virement = employe("MGIT-1", new Document("rib", "SN-RIB-1").append("banque", "CBAO"));
        ObjectId banqueSeule = employe("MGIT-2", new Document("rib", " ").append("banque", "BICIS"));
        ObjectId dejaSaisi = employe("MGIT-3", new Document("rib", "SN-ANCIEN").append("modePaiement",
                new Document("type", "MOBILE_MONEY").append("compte", "+221770000000")));
        ObjectId rien = employe("MGIT-4", new Document());

        employes.executer();

        DossierEmploye e1 = mongoTemplate.findById(virement.toHexString(), DossierEmploye.class);
        assertThat(e1.getModePaiement().getType()).isEqualTo(TypePaiement.VIREMENT);
        assertThat(e1.getModePaiement().getCompte()).isEqualTo("SN-RIB-1");
        assertThat(e1.getModePaiement().getBanque()).isEqualTo("CBAO");
        assertThat(brut(virement)).doesNotContainKeys("rib", "banque");

        assertThat(brut(banqueSeule)).doesNotContainKeys("rib", "banque", "modePaiement");
        assertThat(brut(banqueSeule).getString("banqueOrigine")).as("pas de mode deviné, rien de perdu").isEqualTo("BICIS");

        DossierEmploye e3 = mongoTemplate.findById(dejaSaisi.toHexString(), DossierEmploye.class);
        assertThat(e3.getModePaiement().getType()).as("jamais remplacé").isEqualTo(TypePaiement.MOBILE_MONEY);
        assertThat(brut(dejaSaisi).getString("ribOrigine")).isEqualTo("SN-ANCIEN");
        assertThat(brut(rien)).doesNotContainKey("modePaiement");

        Document r = rapport(EmployesModePaiementMigration.ID);
        Document comptages = r.get("comptages", Document.class);
        assertThat(comptages.getInteger("modePaiementVirement")).isEqualTo(1);
        assertThat(comptages.getInteger("banqueSansRib")).isEqualTo(1);
        assertThat(comptages.getInteger("modePaiementDejaPresent")).isEqualTo(1);
        assertThat(r.toJson()).doesNotContain("SN-RIB").doesNotContain("CBAO");

        long rapports = nombre(EmployesModePaiementMigration.ID);
        employes.executer();
        assertThat(nombre(EmployesModePaiementMigration.ID)).as("rejeu sans effet").isEqualTo(rapports);
    }

    /**
     * Vérification du 18/12 : les bulletins existants (brouillon, validé, payé) gardent exactement
     * leurs montants, leurs numéros IPRES/CSS et leur RIB après 0051 et 0053, alors que la grille et
     * la fiche qui les ont produits perdent ces champs. Comparaison du document brut entier, puis
     * lecture par l'entité.
     */
    @Test
    void bulletins_existants_inchanges_apres_0051_et_0053() {
        ObjectId grille = new ObjectId();
        mongoTemplate.getCollection(GRILLES).insertOne(new Document("_id", grille).append("code", "MGIT-BUL")
                .append("salaireBase", 300_000L).append("numeroIpres", "IPRES-GRILLE").append("rib", "SN-RIB-GRILLE")
                .append("banque", "CBAO").append("actif", true));
        ObjectId employe = employe("MGIT-BUL", new Document("rib", "SN-RIB-FICHE").append("banque", "SGBS"));

        List<Document> avant = List.of(
                bulletin(employe, "BROUILLON", 11, null, null),
                bulletin(employe, "VALIDE", 10, LocalDate.of(2026, 11, 5), null),
                bulletin(employe, "PAYE", 9, LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 30)));
        mongoTemplate.getCollection(BULLETINS).insertMany(avant);

        grilles.executer();
        employes.executer();

        assertThat(brut(employe)).as("la fiche a bien migré").doesNotContainKeys("rib", "banque");
        assertThat(mongoTemplate.getCollection(GRILLES).find(new Document("_id", grille)).first())
                .as("la grille a bien migré").doesNotContainKeys("salaireBase", "rib", "numeroIpres");
        for (Document d : avant) {
            Document apres = mongoTemplate.getCollection(BULLETINS).find(new Document("_id", d.get("_id"))).first();
            assertThat(apres).as("bulletin " + d.getString("statut") + " identique").isEqualTo(d);

            BulletinPaie b = mongoTemplate.findById(d.getObjectId("_id").toHexString(), BulletinPaie.class);
            assertThat(b.getStatut().name()).isEqualTo(d.getString("statut"));
            assertThat(b.getSalaireBrut()).isEqualTo(345_000L);
            assertThat(b.getTotalCotisationsSalariales()).isEqualTo(19_320L);
            assertThat(b.getTotalCotisationsPatronales()).isEqualTo(48_300L);
            assertThat(b.getImpotRevenu()).isEqualTo(12_500L);
            assertThat(b.getNetAPayer()).isEqualTo(313_180L);
            assertThat(b.getCoutTotalEmployeur()).isEqualTo(393_300L);
            assertThat(b.getLignes()).hasSize(2);
            assertThat(b.getLignes().get(0).getMontantSalarial()).isEqualTo(300_000L);
            assertThat(b.getNumeroIpres()).isEqualTo("IPRES-BUL-001");
            assertThat(b.getNumeroCss()).isEqualTo("CSS-BUL-001");
            assertThat(b.getRib()).isEqualTo("SN-RIB-BULLETIN");
            assertThat(b.getBanque()).isEqualTo("BICIS");
            assertThat(b.getGrilleDateEffet()).as("pas recalculée").isNull();
            assertThat(b.getModePaiement()).as("pas recalculé").isNull();
        }
    }

    private Document bulletin(ObjectId employe, String statut, int mois, LocalDate validation, LocalDate paiement) {
        Document d = new Document("_id", new ObjectId()).append("employeId", employe.toHexString())
                .append("matricule", "MGIT-BUL").append("nom", "Essai").append("prenom", "Bulletin")
                .append("categorieCode", "MGIT-BUL")
                .append("numeroIpres", "IPRES-BUL-001").append("numeroCss", "CSS-BUL-001")
                .append("rib", "SN-RIB-BULLETIN").append("banque", "BICIS")
                .append("periode", new Document("mois", mois).append("annee", 2026))
                .append("joursTravailles", 22).append("joursAbsence", 0).append("joursConge", 0)
                .append("heuresSupTotal", 0.0).append("heuresSupMajoreesEquivalent", 0.0)
                .append("lignes", List.of(
                        new Document("code", "SB").append("libelle", "Salaire de base").append("nature", "GAIN")
                                .append("base", 300_000L).append("montantSalarial", 300_000L),
                        new Document("code", "TR").append("libelle", "Transport").append("nature", "GAIN")
                                .append("base", 45_000L).append("montantSalarial", 45_000L)))
                .append("salaireBrut", 345_000L).append("totalCotisationsSalariales", 19_320L)
                .append("totalCotisationsPatronales", 48_300L).append("impotRevenu", 12_500L).append("trimf", 0L)
                .append("netAPayer", 313_180L).append("coutTotalEmployeur", 393_300L)
                .append("statut", statut).append("dateCalcul", java.util.Date.from(
                        LocalDate.of(2026, mois, 28).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()));
        if (validation != null) {
            d.append("dateValidation", java.util.Date.from(validation.atStartOfDay(java.time.ZoneOffset.UTC).toInstant()));
        }
        if (paiement != null) {
            d.append("datePaiement", java.util.Date.from(paiement.atStartOfDay(java.time.ZoneOffset.UTC).toInstant()));
        }
        return d;
    }

    private ObjectId employe(String matricule, Document champs) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(EMPLOYES).insertOne(new Document("_id", id).append("matricule", matricule)
                .append("nom", "Essai").append("statut", "ACTIF").append("version", 0L));
        if (!champs.isEmpty()) {
            mongoTemplate.getCollection(EMPLOYES).updateOne(new Document("_id", id), new Document("$set", champs));
        }
        return id;
    }

    private Document brut(ObjectId id) {
        return mongoTemplate.getCollection(EMPLOYES).find(new Document("_id", id)).first();
    }

    private Document rapport(String id) {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION).find(new Document("migrationId", id)).first();
    }

    private long nombre(String id) {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION).countDocuments(new Document("migrationId", id));
    }
}
