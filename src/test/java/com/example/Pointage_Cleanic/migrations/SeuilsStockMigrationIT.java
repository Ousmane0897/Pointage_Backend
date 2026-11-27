package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.stockv2.SeuilsStock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDate;
import java.time.Period;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migration 0020 (lot 1 / 1c, D7) : les seuils Stock appliqués avant 1c sont repris clé par clé,
 * à l'identique (constantes du serveur, valeurs du front, dormance effective de 6 mois) ; rejeu
 * sans effet ; une version future ne change rien aujourd'hui.
 */
class SeuilsStockMigrationIT extends SecuriteITBase {

    /** Valeurs appliquées avant 1c (ValorisationSupport, ApprovisionnementService, front). */
    private static final Map<String, Object> AVANT_1C = new LinkedHashMap<>();

    static {
        AVANT_1C.put(Stock.SEUIL_DERIVE_PCT, 20.0);
        AVANT_1C.put(Stock.SEUIL_DERIVE_CRITIQUE_PCT, 40.0);
        AVANT_1C.put(Stock.MARGE_MINI_PCT, 15.0);
        AVANT_1C.put(Stock.ECART_COUT_ANORMAL_PCT, 50.0);
        AVANT_1C.put(Stock.DORMANCE, "P6M");
        AVANT_1C.put(Stock.APPRO_NB_MOIS, 3L);
        AVANT_1C.put(Stock.ECART_INVENTAIRE_DEFAUT_PCT, 5.0);
        AVANT_1C.put(Stock.PLAFOND_ALERTE_PCT, 90.0);
        AVANT_1C.put(Stock.PLAFOND_DEPASSEMENT_PCT, 100.0);
        AVANT_1C.put(Stock.SURCONSOMMATION_PCT, 30.0);
    }

    @Autowired private SeuilsStockMigration migration;
    @Autowired private ParametreService parametres;
    @Autowired private SeuilsStock seuils;
    @Autowired private EcrivainParametresMigration ecrivain;

    @BeforeEach
    void rejouerSurBaseVide() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").regex("^stock\\.")), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(SeuilsStockMigration.ID)), "migration_rapports");
        AVANT_1C.keySet().forEach(parametres::invalider);
        migration.executer();
    }

    @Test
    void valeurs_identiques_cle_par_cle_avec_une_version_migree() {
        LocalDate aujourdhui = parametres.aujourdhui();
        AVANT_1C.forEach((cle, attendu) -> {
            assertThat(parametres.valeurA(cle, aujourdhui)).as(cle).isEqualTo(attendu);
            assertThat(parametres.versions(cle)).as(cle).singleElement().satisfies(v -> {
                assertThat(v.dateEffet()).isEqualTo(EcrivainParametresMigration.DEBUT_HISTORIQUE);
                assertThat(v.origine()).isEqualTo(OrigineVersion.MIGRATION);
                assertThat(v.saisiPar()).isEqualTo(EcrivainParametresMigration.AUTEUR);
            });
        });
        assertThat(seuils.dormance(aujourdhui)).isEqualTo(Period.ofMonths(6));
        assertThat(seuils.nbMoisAppro(null)).isEqualTo(3);
    }

    @Test
    void rejeu_sans_effet() {
        long versions = mongoTemplate.count(Query.query(Criteria.where("cle").regex("^stock\\.")), Parametre.class);
        migration.executer();
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").regex("^stock\\.")), Parametre.class))
                .isEqualTo(versions);
        assertThat(mongoTemplate.count(Query.query(Criteria.where("migrationId").is(SeuilsStockMigration.ID)),
                "migration_rapports")).isEqualTo(1);
    }

    @Test
    void une_version_future_ne_change_rien_aujourd_hui() throws Exception {
        LocalDate dansUnMois = parametres.aujourdhui().plusMonths(1).withDayOfMonth(1);
        ecrivain.ecrire(Stock.SEUIL_DERIVE_PCT, 25.0, dansUnMois, OrigineVersion.MIGRATION, "Essai de version future");

        assertThat(seuils.seuilDerivePct(null)).isEqualTo(20.0);
        assertThat(seuils.seuilDerivePct(dansUnMois)).isEqualTo(25.0);
        mockMvc.perform(avec(get("/api/parametres/valeurs").param("module", "stock"),
                        jetonAvec("{\"stock\":{\"tableauBordFinancier\":true}}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['" + Stock.SEUIL_DERIVE_PCT + "']").value(20.0))
                .andExpect(jsonPath("$['" + Stock.DORMANCE + "']").value("P6M"));
    }
}
