package com.example.Pointage_Cleanic.services.sms;

import com.example.Pointage_Cleanic.Enum.sms.StatutSms;
import com.example.Pointage_Cleanic.Enum.sms.UsageSms;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Critère 1k « FournisseurSmsFacticeIT » (écart 2 accepté le 28/12) : le SMS « envoyé » par le faux
 * fournisseur est inscrit dans {@code sms_envoyes} <b>sans son texte</b> ni le numéro en clair, et
 * son texte n'existe que dans la mémoire du faux fournisseur.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class FournisseurSmsFacticeIT extends MongoTestContainer {

    private static final String NUMERO = "+221771234534";
    private static final String TEXTE = "Message d'essai 987654";

    @Autowired private ServiceSms serviceSms;
    @Autowired private FournisseurSms fournisseur;
    @Autowired private FournisseurSmsFactice factice;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    void preparer() {
        mongoTemplate.remove(new Query(), SmsEnvoye.class);
        factice.vider();
    }

    @Test
    void factice_est_le_fournisseur_par_defaut_hors_prod() {
        assertThat(fournisseur).isSameAs(factice);
        assertThat(serviceSms.disponible()).isTrue();
        assertThat(serviceSms.nomFournisseur()).isEqualTo("factice");
    }

    @Test
    void le_sms_apparait_dans_sms_envoyes_sans_texte_et_en_memoire() {
        SmsEnvoye e = serviceSms.envoyer("compte-1", NUMERO, TEXTE, UsageSms.NOTIFICATION, "ref-1");

        assertThat(e.getStatut()).isEqualTo(StatutSms.ENVOYE);
        List<SmsEnvoye> journal = mongoTemplate.findAll(SmsEnvoye.class);
        assertThat(journal).singleElement().satisfies(s -> {
            assertThat(s.getCompteId()).isEqualTo("compte-1");
            assertThat(s.getUsage()).isEqualTo(UsageSms.NOTIFICATION);
            assertThat(s.getNumeroMasque()).isEqualTo("+221 •• ••• •• 34");
            assertThat(s.getNumeroEmpreinte()).isNotBlank().isNotEqualTo(NUMERO);
            assertThat(s.getFournisseur()).isEqualTo("factice");
            assertThat(s.getReferenceFournisseur()).startsWith("FACTICE-");
            assertThat(s.getExpireLe()).isNotNull();
        });
        // Ni le texte ni le numéro en clair dans le document brut.
        Document brut = mongoTemplate.getCollection(SmsEnvoye.COLLECTION).find().first();
        assertThat(brut.toJson()).doesNotContain("987654").doesNotContain("771234534");

        assertThat(factice.dernierPour(NUMERO)).hasValueSatisfying(m -> {
            assertThat(m.message()).isEqualTo(TEXTE);
            assertThat(m.reference()).isEqualTo("ref-1");
        });
    }

    @Test
    void comptages_par_compte_et_par_numero() {
        Instant avant = Instant.now().minusSeconds(5);
        serviceSms.envoyer("compte-1", NUMERO, "a", UsageSms.NOTIFICATION, null);
        serviceSms.envoyer("compte-2", NUMERO, "b", UsageSms.NOTIFICATION, null);

        assertThat(serviceSms.envoisCompteDepuis("compte-1", avant)).isEqualTo(1);
        assertThat(serviceSms.envoisNumeroDepuis(NUMERO, avant)).isEqualTo(2);
        assertThat(serviceSms.envoisNumeroDepuis("+221770000000", avant)).isZero();
        assertThat(serviceSms.dernierEnvoi("compte-1")).isPresent();
    }

    @Test
    void la_memoire_du_factice_est_bornee() {
        for (int i = 0; i < FournisseurSmsFactice.CAPACITE + 5; i++) {
            factice.envoyer(NUMERO, "m" + i, null);
        }
        assertThat(factice.messages()).hasSize(FournisseurSmsFactice.CAPACITE);
        assertThat(factice.messages().get(0).message()).isEqualTo("m" + (FournisseurSmsFactice.CAPACITE + 4));
    }
}
