package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.comptes.Profil;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Règle du plan 1k (§4) : un code du second facteur n'est <b>jamais écrit en clair</b>, ni en base
 * (aucune collection), ni dans le journal applicatif, ni dans le journal des accès. Après un parcours
 * complet (envoi, code faux, renvoi, réussite), chaque code est cherché partout.
 */
@ExtendWith(OutputCaptureExtension.class)
class AucunCodeEnClairIT extends DoubleAuthentificationITBase {

    @Test
    void aucun_code_en_base_ni_dans_les_journaux(CapturedOutput sortie) throws Exception {
        compteAvec("clair.2fa@cleanic.sn", NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        String defi = json(connexion("clair.2fa@cleanic.sn")).get("defi").asText();
        List<String> codes = new ArrayList<>();
        codes.add(dernierCode(NUMERO_DIRECTRICE));
        code(defi, autreCode(codes.get(0)));
        mongoTemplate.updateMulti(new org.springframework.data.mongodb.core.query.Query(),
                new org.springframework.data.mongodb.core.query.Update()
                        .set("le", java.time.Instant.now().minusSeconds(61)),
                com.example.Pointage_Cleanic.entities.sms.SmsEnvoye.class);
        renvoi(defi);
        codes.add(dernierCode(NUMERO_DIRECTRICE));
        assertThat(code(defi, codes.get(1)).getStatus()).isEqualTo(200);

        for (String code : codes) {
            Pattern seul = Pattern.compile("(?<![0-9A-Za-z])" + code + "(?![0-9A-Za-z])");
            for (String collection : mongoTemplate.getCollectionNames()) {
                for (Document d : mongoTemplate.getCollection(collection).find()) {
                    assertThat(seul.matcher(d.toJson()).find())
                            .as("code en clair dans " + collection).isFalse();
                }
            }
            assertThat(seul.matcher(sortie.getAll()).find()).as("code en clair dans le journal applicatif").isFalse();
        }
        // Le défi n'est pas non plus stocké en clair.
        for (String collection : mongoTemplate.getCollectionNames()) {
            for (Document d : mongoTemplate.getCollection(collection).find()) {
                assertThat(d.toJson()).as("défi en clair dans " + collection).doesNotContain(defi);
            }
        }
    }
}
