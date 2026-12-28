package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.exception.FichierException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Critère 1i « StockageFichiersIT » (D12) : un dépôt GridFS se relit à l'identique, avec sa taille,
 * son sha256 et le type reconnu par sa signature (jamais par le nom) ; un contenu vide ou trop gros
 * est refusé sans rien laisser dans GridFS.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class StockageFichiersIT extends MongoTestContainer {

    @Autowired private StockageFichiers stockage;
    @Autowired private MongoTemplate mongoTemplate;

    @Test
    void un_depot_se_relit_a_l_identique_avec_sa_taille_son_sha256_et_son_type() throws Exception {
        byte[] pdf = FichiersDeTest.pdf(300_000);
        StockageFichiers.ResultatDepot r = stockage.deposer(new ByteArrayInputStream(pdf), 0);

        assertThat(r.mimeType()).isEqualTo("application/pdf");
        assertThat(r.taille()).isEqualTo(pdf.length);
        assertThat(r.sha256()).isEqualTo(sha256(pdf));
        assertThat(stockage.existe(r.stockageRef())).isTrue();
        try (InputStream lu = stockage.lire(r.stockageRef())) {
            assertThat(lu.readAllBytes()).isEqualTo(pdf);
        }
    }

    @Test
    void le_type_vient_de_la_signature_du_contenu() {
        assertThat(stockage.deposer(new ByteArrayInputStream(FichiersDeTest.png()), 0).mimeType()).isEqualTo("image/png");
        assertThat(stockage.deposer(new ByteArrayInputStream(FichiersDeTest.jpeg()), 0).mimeType()).isEqualTo("image/jpeg");
        assertThat(stockage.deposer(new ByteArrayInputStream(FichiersDeTest.executable()), 0).mimeType())
                .isNotIn("application/pdf", "image/png", "image/jpeg", "image/webp");
    }

    @Test
    void un_contenu_vide_ou_trop_gros_est_refuse_sans_rien_laisser_dans_gridfs() {
        long avant = mongoTemplate.getCollection("fs.files").countDocuments();
        long chunksAvant = mongoTemplate.getCollection("fs.chunks").countDocuments();

        assertThatThrownBy(() -> stockage.deposer(new ByteArrayInputStream(new byte[0]), 0))
                .isInstanceOf(FichierException.class).extracting("code").isEqualTo("FICHIER_VIDE");
        assertThatThrownBy(() -> stockage.deposer(new ByteArrayInputStream(FichiersDeTest.pdf(1_500_000)), 1_000_000))
                .isInstanceOf(FichierException.class).extracting("code").isEqualTo("TROP_VOLUMINEUX");

        assertThat(mongoTemplate.getCollection("fs.files").countDocuments()).isEqualTo(avant);
        assertThat(mongoTemplate.getCollection("fs.chunks").countDocuments()).isEqualTo(chunksAvant);
    }

    @Test
    void une_reference_inconnue_n_existe_pas() {
        assertThat(stockage.existe("0123456789abcdef01234567")).isFalse();
        assertThat(stockage.existe("pas-un-identifiant")).isFalse();
        assertThatThrownBy(() -> stockage.lire("0123456789abcdef01234567")).isInstanceOf(ResourceNotFoundException.class);
    }

    private static String sha256(byte[] contenu) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenu));
    }

    /** Contenus construits pour les tests : signatures réelles, remplissage déterministe. */
    static final class FichiersDeTest {
        private FichiersDeTest() {
        }

        static byte[] pdf(int taille) {
            byte[] entete = "%PDF-1.4\n%essai\n".getBytes(StandardCharsets.US_ASCII);
            byte[] fin = "\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
            byte[] b = new byte[Math.max(taille, entete.length + fin.length)];
            for (int i = 0; i < b.length; i++) {
                b[i] = (byte) ('a' + i % 26);
            }
            System.arraycopy(entete, 0, b, 0, entete.length);
            System.arraycopy(fin, 0, b, b.length - fin.length, fin.length);
            return b;
        }

        static byte[] png() {
            byte[] b = Arrays.copyOf(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                    0, 0, 0, 0x0D, 'I', 'H', 'D', 'R'}, 64);
            return b;
        }

        static byte[] jpeg() {
            return Arrays.copyOf(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10,
                    'J', 'F', 'I', 'F', 0}, 64);
        }

        static byte[] executable() {
            return Arrays.copyOf(new byte[]{'M', 'Z', (byte) 0x90, 0}, 128);
        }
    }
}
