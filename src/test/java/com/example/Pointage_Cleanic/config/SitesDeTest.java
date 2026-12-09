package com.example.Pointage_Cleanic.config;

import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sites du référentiel pour les tests d'intégration qui affectent des employés par nom
 * (lot 1 / 1d : une affectation en cours doit désigner un site existant). Chaque nom donne
 * exactement un site : les homonymes laissés par d'autres tests sont retirés d'abord, pour que
 * le rattachement ne soit jamais ambigu.
 */
public final class SitesDeTest {

    private SitesDeTest() {
    }

    /** Retire les sites de ces noms ou codes (normalisés). */
    public static void retirer(MongoTemplate mongoTemplate, String... noms) {
        var cles = java.util.Arrays.stream(noms).map(Normalisation::texte).toList();
        mongoTemplate.findAll(SiteClient.class).stream()
                .filter(s -> cles.contains(Normalisation.texte(s.getNom())) || cles.contains(Normalisation.texte(s.getCode())))
                .forEach(mongoTemplate::remove);
    }

    /** Nom → id du site créé. */
    public static Map<String, String> assurer(MongoTemplate mongoTemplate, String... noms) {
        Map<String, String> ids = new LinkedHashMap<>();
        var tous = mongoTemplate.findAll(SiteClient.class);
        for (String nom : noms) {
            String cle = Normalisation.texte(nom);
            tous.stream()
                    .filter(s -> cle.equals(Normalisation.texte(s.getNom())) || cle.equals(Normalisation.texte(s.getCode())))
                    .forEach(mongoTemplate::remove);
            SiteClient s = mongoTemplate.save(SiteClient.builder()
                    .code("T-" + cle.replace(' ', '-').toUpperCase()).nom(nom).actif(true).build());
            ids.put(nom, s.getId());
        }
        return ids;
    }
}
