package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Job hebdomadaire des dépôts GridFS orphelins (lot 1 / 1i, B5) : seuls les dépôts sans métadonnée de
 * plus de 7 jours, et les morceaux d'un dépôt inachevé de plus de 7 jours, sont retirés ; un fichier
 * qui a une métadonnée reste, quel que soit son statut ; chaque retrait va au journal d'audit ;
 * un second passage ne trouve rien. Garde-fou : au-delà du seuil (50 par défaut), rien n'est retiré,
 * une alerte part au journal d'audit et chaque passage la renouvelle jusqu'à l'intervention.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class OrphelinsFichiersJobIT extends MongoTestContainer {

    @Autowired private StockageFichiers stockage;
    @Autowired private OrphelinsFichiersJob job;
    @Autowired private MongoTemplate mongoTemplate;

    private static final Instant IL_Y_A_8_JOURS = Instant.now().minus(Duration.ofDays(8));

    private String deposer(byte[] octets, boolean ancien) {
        String ref = stockage.deposer(new ByteArrayInputStream(octets), 0).stockageRef();
        if (ancien) {
            mongoTemplate.getCollection("fs.files").updateOne(new Document("_id", new ObjectId(ref)),
                    new Document("$set", new Document("uploadDate", Date.from(IL_Y_A_8_JOURS))));
        }
        return ref;
    }

    private void decrire(String ref, StatutFichier statut) {
        mongoTemplate.save(Fichier.builder().stockageRef(ref).nomOriginal("f.pdf").mimeType("application/pdf")
                .taille(1).sha256("x").proprietaire(new Fichier.Proprietaire(TypeProprietaireFichier.ARTICLE, "art-orph"))
                .categorie(CategorieFichier.AUTRE).statut(statut).origine("SAISIE").creeLe(Instant.now()).build());
    }

    private long morceaux(Object filesId) {
        return mongoTemplate.getCollection("fs.chunks").countDocuments(new Document("files_id", filesId));
    }

    private ObjectId idDate(Instant date) {
        return new ObjectId(String.format("%08x", date.getEpochSecond()) + "00000000000000" + "01");
    }

    @Test
    void seuls_les_depots_sans_metadonnee_de_plus_de_7_jours_sont_retires_et_traces() {
        byte[] pdf = StockageFichiersIT.FichiersDeTest.pdf(600_000); // plusieurs morceaux
        String orphelinAncien = deposer(pdf, true);
        String orphelinRecent = deposer(pdf, false);
        String actifAncien = deposer(pdf, true);
        String remplaceAncien = deposer(pdf, true);
        String retireAncien = deposer(pdf, true);
        decrire(actifAncien, StatutFichier.ACTIF);
        decrire(remplaceAncien, StatutFichier.REMPLACE);
        decrire(retireAncien, StatutFichier.RETIRE);
        // Dépôt inachevé : des morceaux sans fs.files, ancien et récent.
        ObjectId inacheveAncien = idDate(IL_Y_A_8_JOURS);
        ObjectId inacheveRecent = new ObjectId();
        for (ObjectId id : new ObjectId[]{inacheveAncien, inacheveRecent}) {
            mongoTemplate.getCollection("fs.chunks").insertOne(new Document("files_id", id).append("n", 0)
                    .append("data", new Binary(new byte[]{1, 2, 3})));
        }
        long morceauxOrphelin = morceaux(new ObjectId(orphelinAncien));
        assertThat(morceauxOrphelin).isGreaterThan(1);

        OrphelinsFichiersJob.Resultat r = job.nettoyer();

        assertThat(r.depotsRetires()).isEqualTo(1);
        assertThat(r.octetsLiberes()).isEqualTo(pdf.length);
        assertThat(r.depotsInachevesRetires()).isEqualTo(1);
        assertThat(stockage.existe(orphelinAncien)).isFalse();
        assertThat(morceaux(new ObjectId(orphelinAncien))).as("morceaux retirés avec le dépôt").isZero();
        assertThat(stockage.existe(orphelinRecent)).as("moins de 7 jours : transaction peut-être en cours").isTrue();
        assertThat(stockage.existe(actifAncien)).isTrue();
        assertThat(stockage.existe(remplaceAncien)).as("un fichier remplacé n'est jamais supprimé").isTrue();
        assertThat(stockage.existe(retireAncien)).as("un fichier retiré n'est jamais supprimé").isTrue();
        assertThat(morceaux(inacheveAncien)).isZero();
        assertThat(morceaux(inacheveRecent)).isEqualTo(1);

        Document trace = mongoTemplate.getCollection(JournalAudit.COLLECTION)
                .find(new Document("objetId", orphelinAncien)).first();
        assertThat(trace).isNotNull();
        assertThat(trace.getString("action")).isEqualTo(ActionAudit.PURGE.name());
        assertThat(trace.getString("objetType")).isEqualTo(OrphelinsFichiersJob.OBJET_DEPOT);
        assertThat(mongoTemplate.getCollection(JournalAudit.COLLECTION)
                .countDocuments(new Document("objetId", inacheveAncien.toHexString()))).isEqualTo(1);

        OrphelinsFichiersJob.Resultat second = job.nettoyer();
        assertThat(second.depotsRetires()).as("rejouable").isZero();
        assertThat(second.depotsInachevesRetires()).isZero();
        mongoTemplate.getCollection("fs.chunks").deleteMany(new Document("files_id", inacheveRecent));
    }

    @Test
    void au_dela_du_seuil_rien_n_est_retire_et_une_alerte_est_ecrite() {
        byte[] petit = StockageFichiersIT.FichiersDeTest.pdf(2_000);
        java.util.List<String> orphelins = new java.util.ArrayList<>();
        for (int i = 0; i < 50; i++) {
            orphelins.add(deposer(petit, true));
        }
        ObjectId inacheve = new ObjectId(String.format("%08x", IL_Y_A_8_JOURS.getEpochSecond()) + "00000000000000" + "02");
        mongoTemplate.getCollection("fs.chunks").insertOne(new Document("files_id", inacheve).append("n", 0)
                .append("data", new Binary(new byte[]{1, 2, 3})));
        long alertesAvant = alertes();

        // 50 dépôts + 1 dépôt inachevé = 51 > 50 (seuil par défaut) : rien n'est retiré.
        OrphelinsFichiersJob.Resultat r = job.nettoyer();

        assertThat(r.suspendu()).isTrue();
        assertThat(r.candidats()).isEqualTo(51);
        assertThat(r.depotsRetires()).isZero();
        assertThat(r.depotsInachevesRetires()).isZero();
        assertThat(orphelins).allSatisfy(ref -> assertThat(stockage.existe(ref)).isTrue());
        assertThat(morceaux(inacheve)).isEqualTo(1);
        assertThat(alertes()).isEqualTo(alertesAvant + 1);
        Document alerte = mongoTemplate.getCollection(JournalAudit.COLLECTION)
                .find(new Document("action", ActionAudit.ALERTE.name())).sort(new Document("le", -1)).first();
        assertThat(alerte.getString("objetType")).isEqualTo(OrphelinsFichiersJob.OBJET_ALERTE);
        assertThat(alerte.getString("motif")).contains("51").contains("seuil de 50").contains("Rien n'a été retiré");
        assertThat(mongoTemplate.getCollection(JournalAudit.COLLECTION).countDocuments(new Document("action",
                ActionAudit.PURGE.name()).append("objetId", new Document("$in", orphelins)))).isZero();

        // Sans intervention, le passage suivant renouvelle l'alerte.
        assertThat(job.nettoyer().suspendu()).isTrue();
        assertThat(alertes()).isEqualTo(alertesAvant + 2);

        // Intervention : seuil relevé le temps d'un passage, tout est retiré et tracé.
        OrphelinsFichiersJob.Resultat apres = job.nettoyer(51);
        assertThat(apres.suspendu()).isFalse();
        assertThat(apres.depotsRetires()).isEqualTo(50);
        assertThat(apres.octetsLiberes()).isEqualTo(50L * petit.length);
        assertThat(apres.depotsInachevesRetires()).isEqualTo(1);
        assertThat(orphelins).allSatisfy(ref -> assertThat(stockage.existe(ref)).isFalse());
        assertThat(morceaux(inacheve)).isZero();
        assertThat(alertes()).isEqualTo(alertesAvant + 2);
    }

    private long alertes() {
        return mongoTemplate.getCollection(JournalAudit.COLLECTION)
                .countDocuments(new Document("action", ActionAudit.ALERTE.name()));
    }
}
