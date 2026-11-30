package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Entreprise;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Identité de l'entreprise reprise des anciens gabarits de mail (lot 1 / 1c, D16), ChangeUnit
 * 0022 : <b>seule classe du code</b> qui porte les valeurs propres à Cleanic
 * ({@code AucuneValeurCleanicTest}). Écrites en version {@code 2000-01-01} (les messages envoyés
 * après la migration sont identiques à ceux d'avant), modifiables ensuite dans « Seuils et
 * listes ». NINEA et numéros d'employeur restent vides (à renseigner par la Direction).
 *
 * <p>Rejouable : une clé déjà renseignée n'est pas réécrite ; rapport seulement si la migration
 * écrit.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ValeursEntrepriseInitiales {

    public static final String ID = "0022-valeurs-entreprise";

    /** Valeurs des gabarits de mail avant 1c. */
    public static final Map<String, String> VALEURS = valeurs();

    private static Map<String, String> valeurs() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(Entreprise.RAISON_SOCIALE, "Cleanic Sénégal");
        m.put(Entreprise.NOM_APPLICATION, "PointIC");
        m.put(Entreprise.SIGNATURE_EQUIPE, "L'équipe Technique Cleanic Sénégal");
        m.put(Entreprise.PIED_DE_PAGE_MAIL, "Cleanic Sénégal • Solutions Digitales");
        m.put(Entreprise.EMAIL_SUPPORT, "support@cleanicsenegal.com");
        m.put(Entreprise.SITE_WEB, "https://cleanicsenegal.com");
        m.put(Entreprise.VILLE, "Dakar, Sénégal");
        return m;
    }

    private final EcrivainParametresMigration ecrivain;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        List<String> ecrites = new ArrayList<>();
        VALEURS.forEach((cle, valeur) -> {
            if (!ecrivain.dejaRenseigne(cle) && ecrivain.ecrire(cle, valeur, EcrivainParametresMigration.DEBUT_HISTORIQUE,
                    OrigineVersion.MIGRATION, "Reprise des gabarits de mail (valeurs en dur avant 1c)")) {
                ecrites.add(cle);
            }
        });
        if (ecrites.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("cles", ecrites.size()))
                .append("cles", ecrites)
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} clé(s) d'identité de l'entreprise écrite(s)", ID, ecrites.size());
    }
}
