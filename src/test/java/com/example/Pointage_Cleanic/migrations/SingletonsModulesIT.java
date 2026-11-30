package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.productionchimie.ParametresProductionChimie;
import com.example.Pointage_Cleanic.entities.stockv2.ParametrageValorisation;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.ProductionChimie;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.productionchimie.ParametresProductionChimieService;
import com.example.Pointage_Cleanic.services.stockv2.ParametrageValorisationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrations 0017 (tolérance de la production chimie) et 0018 (méthode de valorisation) : valeurs
 * reprises à l'identique, singletons archivés, méthode « non définie » conservée sans singleton,
 * rejeu sans effet ; saisie datée réservée au super-admin (lot 1 / 1c, D7).
 */
class SingletonsModulesIT extends SecuriteITBase {

    @Autowired private SingletonsModulesMigration migration;
    @Autowired private ParametresProductionChimieService chimie;
    @Autowired private ParametrageValorisationService valorisation;
    @Autowired private ParametreService parametres;

    @BeforeEach
    void baseSansParametres() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").in(ProductionChimie.TOLERANCE_TOTAL_PCT,
                Stock.METHODE_VALORISATION)), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").in(SingletonsModulesMigration.ID_CHIMIE,
                SingletonsModulesMigration.ID_VALORISATION)), "migration_rapports");
        for (String c : List.of(SingletonsModulesMigration.SOURCE_CHIMIE, SingletonsModulesMigration.SOURCE_VALORISATION)) {
            mongoTemplate.dropCollection(c);
            mongoTemplate.dropCollection("archive_" + c);
        }
        parametres.invalider(ProductionChimie.TOLERANCE_TOTAL_PCT);
        parametres.invalider(Stock.METHODE_VALORISATION);
    }

    @Test
    void singletons_repris_a_l_identique_puis_archives() {
        mongoTemplate.save(ParametresProductionChimie.builder().toleranceTotalPct(0.5).build(),
                SingletonsModulesMigration.SOURCE_CHIMIE);
        mongoTemplate.save(ParametrageValorisation.builder().id("GLOBAL").methodeDefaut(MethodeValorisation.CUMP).build(),
                SingletonsModulesMigration.SOURCE_VALORISATION);

        migration.productionChimie();
        migration.valorisation();

        LocalDate aujourdhui = parametres.aujourdhui();
        assertThat(chimie.toleranceA(aujourdhui)).isEqualTo(0.5);
        assertThat(valorisation.methodeDefaut(aujourdhui)).isEqualTo(MethodeValorisation.CUMP);
        assertThat(mongoTemplate.collectionExists("archive_" + SingletonsModulesMigration.SOURCE_CHIMIE)).isTrue();
        assertThat(mongoTemplate.collectionExists("archive_" + SingletonsModulesMigration.SOURCE_VALORISATION)).isTrue();

        long rapports = mongoTemplate.count(new Query(), "migration_rapports");
        migration.productionChimie();
        migration.valorisation();
        assertThat(mongoTemplate.count(new Query(), "migration_rapports")).isEqualTo(rapports);
    }

    @Test
    void sans_singleton_tolerance_par_defaut_et_methode_non_definie() {
        migration.productionChimie();
        migration.valorisation();

        LocalDate aujourdhui = parametres.aujourdhui();
        assertThat(chimie.toleranceA(aujourdhui)).isEqualTo(0.1);
        assertThat(valorisation.methodeDefaut(aujourdhui)).isNull();
        assertThat(valorisation.get(aujourdhui).getMethodeDefaut()).isEqualTo(MethodeValorisation.FIXE);
        assertThat(parametres.versions(Stock.METHODE_VALORISATION)).isEmpty();
    }

    @Test
    void saisie_datee_super_admin_seul() throws Exception {
        migration.productionChimie();
        LocalDate demain = parametres.aujourdhui().plusDays(1);

        String toleranceCorps = objectMapper.writeValueAsString(Map.of(
                "toleranceTotalPct", 0.2, "dateEffet", demain.toString(), "motif", "Nouvelle exigence qualité"));
        mockMvc.perform(avec(put("/api/production-chimie/parametres"),
                        jetonAvec("{\"productionChimie\":{\"formulations\":true}}"))
                        .contentType(MediaType.APPLICATION_JSON).content(toleranceCorps))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(put("/api/production-chimie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(toleranceCorps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toleranceTotalPct").value(0.2));
        mockMvc.perform(avec(get("/api/production-chimie/parametres"), jetonAvec("{\"productionChimie\":{\"lots\":true}}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toleranceTotalPct").value(0.1))
                .andExpect(jsonPath("$.prochaineDateEffet").value(demain.toString()));

        String methodeCorps = objectMapper.writeValueAsString(Map.of(
                "methodeDefaut", "CUMP", "dateEffet", demain.toString(), "motif", "Passage au CUMP décidé"));
        mockMvc.perform(avec(put("/api/stock/valorisation/parametrage"), jetonAvec("{\"stock\":{\"coutUnitaire\":true}}"))
                        .contentType(MediaType.APPLICATION_JSON).content(methodeCorps))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(put("/api/stock/valorisation/parametrage"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(methodeCorps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.methodeDefaut").value("CUMP"));
        assertThat(valorisation.methodeDefaut(parametres.aujourdhui())).isNull();
        assertThat(valorisation.methodeDefaut(demain)).isEqualTo(MethodeValorisation.CUMP);
    }
}
