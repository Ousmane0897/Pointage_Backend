package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.rh.ParametresPaie;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.DefinitionParametre;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Paie;
import com.example.Pointage_Cleanic.services.rh.ParametresPaieService;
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
 * Singleton {@code parametres_paie} vers les paramètres datés (lot 1 / 1c, D7), ChangeUnit 0014.
 *
 * <ul>
 *   <li>chaque champ devient une version {@code 2000-01-01} (auteur « migration ») de sa clé
 *       {@code rh.paie.*} ; un champ absent du singleton (ou un singleton absent) prend le défaut du
 *       catalogue, qui reprend les valeurs de la migration 0010 ;</li>
 *   <li>le singleton est ensuite <b>renommé</b> {@value #ARCHIVE} (non destructif, §3.0) ;</li>
 *   <li>rapport dans {@code migration_rapports} (clés écrites, source de chaque valeur).</li>
 * </ul>
 * Rejouable : une clé déjà renseignée n'est pas réécrite, et rien n'est écrit si tout l'est.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParametresPaieMigration {

    public static final String ID = "0014-parametres-paie";
    static final String SOURCE = "parametres_paie";
    static final String ARCHIVE = "archive_parametres_paie";

    private final EcrivainParametresMigration ecrivain;
    private final CatalogueParametres catalogue;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        ParametresPaie singleton = mongoTemplate.collectionExists(SOURCE)
                ? mongoTemplate.findOne(new org.springframework.data.mongodb.core.query.Query(), ParametresPaie.class, SOURCE)
                : null;
        Map<String, Object> valeurs = valeursDuSingleton(singleton);

        Map<String, String> ecrites = new LinkedHashMap<>();
        for (DefinitionParametre d : catalogue.duModule("rh")) {
            if (!d.cle().startsWith("rh.paie.") || ecrivain.dejaRenseigne(d.cle())) {
                continue;
            }
            Object v = valeurs.get(d.cle());
            String source = v != null ? "singleton" : "défaut du catalogue";
            ecrivain.ecrire(d.cle(), v != null ? v : d.valeurParDefaut(), EcrivainParametresMigration.DEBUT_HISTORIQUE,
                    OrigineVersion.MIGRATION, "Reprise des paramètres de paie (singleton parametres_paie)");
            ecrites.put(d.cle(), source);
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
        log.info("{} : {} clé(s) de paie reprises, singleton archivé : {}", ID, ecrites.size(), archive);
    }

    /** Renomme le singleton en {@value #ARCHIVE} ; faux s'il n'existe pas ou est déjà archivé. */
    private boolean archiver() {
        if (!mongoTemplate.collectionExists(SOURCE) || mongoTemplate.collectionExists(ARCHIVE)) {
            return false;
        }
        mongoTemplate.getCollection(SOURCE).renameCollection(
                new com.mongodb.MongoNamespace(mongoTemplate.getDb().getName(), ARCHIVE));
        return true;
    }

    private static Map<String, Object> valeursDuSingleton(ParametresPaie p) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (p == null) {
            return m;
        }
        m.put(Paie.TAUX_IPRES_GENERAL_SALARIE, p.getTauxIpresGeneralSalarie());
        m.put(Paie.TAUX_IPRES_GENERAL_EMPLOYEUR, p.getTauxIpresGeneralEmployeur());
        m.put(Paie.PLAFOND_IPRES_GENERAL, p.getPlafondIpresGeneral());
        m.put(Paie.TAUX_IPRES_COMPLEMENTAIRE_SALARIE, p.getTauxIpresComplementaireSalarie());
        m.put(Paie.TAUX_IPRES_COMPLEMENTAIRE_EMPLOYEUR, p.getTauxIpresComplementaireEmployeur());
        m.put(Paie.PLAFOND_IPRES_COMPLEMENTAIRE, p.getPlafondIpresComplementaire());
        m.put(Paie.TAUX_CSS_PF_EMPLOYEUR, p.getTauxCssPrestationsFamilialesEmployeur());
        m.put(Paie.PLAFOND_CSS, p.getPlafondCss());
        m.put(Paie.TAUX_AT_MP_DEFAUT, p.getTauxAtMpDefaut());
        m.put(Paie.MONTANT_TRIMF_MENSUEL, p.getMontantTrimfMensuel());
        m.put(Paie.JOURS_OUVRABLES_STANDARD, p.getJoursOuvrablesStandardMois());
        if (p.getBaremeIr() != null && !p.getBaremeIr().isEmpty()) {
            m.put(Paie.BAREME_IR, new ArrayList<>(ParametresPaieService.baremeEnValeur(p.getBaremeIr())));
        }
        return m;
    }
}
