package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.rh.PalierAncienneteCongeDto;
import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.rh.ParametresConges;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.DefinitionParametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Conges;
import com.example.Pointage_Cleanic.services.rh.ParametresCongesService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.core.env.Environment;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Barème des congés vers les paramètres datés (lot 1 / 1c, D7), ChangeUnit 0015.
 *
 * <ul>
 *   <li>source : le singleton {@code parametres_conges} s'il existe ; un champ absent prend le
 *       défaut du catalogue (le barème légal) ;</li>
 *   <li>{@code joursAcquisParMois} sans singleton : la valeur de la propriété
 *       {@code app.conges.jours-acquis-par-mois} telle que l'environnement la donne au moment de la
 *       migration (variable {@code CONGES_JOURS_ACQUIS_PAR_MOIS} du serveur comprise), sinon 2 : un
 *       réglage de la production est conservé alors que la propriété disparaît des fichiers ;</li>
 *   <li>plafond de la majoration enfants absent (aucun plafond) : {@value ParametresCongesService#SANS_PLAFOND} ;</li>
 *   <li>versions {@code 2000-01-01} (auteur « migration »), singleton renommé {@value #ARCHIVE},
 *       rapport dans {@code migration_rapports}.</li>
 * </ul>
 * Rejouable : une clé déjà renseignée n'est pas réécrite.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParametresCongesMigration {

    public static final String ID = "0015-parametres-conges";
    public static final String SOURCE = "parametres_conges";
    public static final String ARCHIVE = "archive_parametres_conges";
    static final String VARIABLE = "CONGES_JOURS_ACQUIS_PAR_MOIS";
    static final String PROPRIETE = "app.conges.jours-acquis-par-mois";

    private final EcrivainParametresMigration ecrivain;
    private final CatalogueParametres catalogue;
    private final MongoTemplate mongoTemplate;
    private final Environment environment;
    private final Clock clock;

    public void executer() {
        ParametresConges singleton = mongoTemplate.collectionExists(SOURCE)
                ? mongoTemplate.findOne(new Query(), ParametresConges.class, SOURCE)
                : null;
        Map<String, Object> valeurs = singleton != null ? valeursDuSingleton(singleton) : valeursSansSingleton();

        Map<String, String> ecrites = new LinkedHashMap<>();
        for (DefinitionParametre d : catalogue.duModule("rh")) {
            if (!d.cle().startsWith("rh.conges.") || ecrivain.dejaRenseigne(d.cle())) {
                continue;
            }
            Object v = valeurs.get(d.cle());
            ecrivain.ecrire(d.cle(), v != null ? v : d.valeurParDefaut(), EcrivainParametresMigration.DEBUT_HISTORIQUE,
                    OrigineVersion.MIGRATION, "Reprise du barème des congés (singleton parametres_conges)");
            ecrites.put(d.cle(), v != null ? (singleton != null ? "singleton" : "propriété") : "défaut du catalogue");
        }
        boolean archive = archiver();
        if (ecrites.isEmpty() && !archive) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document("cles", ecrites.size()).append("singletonArchive", archive))
                .append("sources", new Document(new LinkedHashMap<>(ecrites)))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : {} clé(s) du barème des congés reprises, singleton archivé : {}", ID, ecrites.size(), archive);
    }

    private Map<String, Object> valeursSansSingleton() {
        Map<String, Object> m = new LinkedHashMap<>();
        String brut = environment.getProperty(VARIABLE, environment.getProperty(PROPRIETE));
        if (brut != null && !brut.isBlank()) {
            m.put(Conges.JOURS_ACQUIS_PAR_MOIS, Long.parseLong(brut.trim()));
        }
        return m;
    }

    private static Map<String, Object> valeursDuSingleton(ParametresConges p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(Conges.JOURS_ACQUIS_PAR_MOIS, p.getJoursAcquisParMois());
        m.put(Conges.SUPPLEMENT_ENFANTS_ACTIF, p.getSupplementEnfantsActif());
        m.put(Conges.JOURS_PAR_ENFANT, p.getJoursParEnfant());
        m.put(Conges.AGE_MAX_ENFANT, p.getAgeMaxEnfant());
        m.put(Conges.RESERVER_AUX_MERES, p.getReserverAuxMeres());
        m.put(Conges.PLAFOND_JOURS_ENFANTS, p.getPlafondJoursEnfants() == null
                ? ParametresCongesService.SANS_PLAFOND : p.getPlafondJoursEnfants().longValue());
        m.put(Conges.SUPPLEMENT_ANCIENNETE_ACTIF, p.getSupplementAncienneteActif());
        m.put(Conges.PRORATISER_SUPPLEMENTS, p.getProratiserSupplements());
        if (p.getPaliersAnciennete() != null) {
            m.put(Conges.PALIERS_ANCIENNETE, ParametresCongesService.paliersEnValeur(p.getPaliersAnciennete().stream()
                    .filter(x -> x != null && x.getAnneesAnciennete() != null && x.getJoursSupplementaires() != null)
                    .map(x -> PalierAncienneteCongeDto.builder()
                            .anneesAnciennete(x.getAnneesAnciennete())
                            .joursSupplementaires(x.getJoursSupplementaires())
                            .build())
                    .toList()));
        }
        return m;
    }

    private boolean archiver() {
        if (!mongoTemplate.collectionExists(SOURCE) || mongoTemplate.collectionExists(ARCHIVE)) {
            return false;
        }
        mongoTemplate.getCollection(SOURCE).renameCollection(
                new com.mongodb.MongoNamespace(mongoTemplate.getDb().getName(), ARCHIVE));
        return true;
    }
}
