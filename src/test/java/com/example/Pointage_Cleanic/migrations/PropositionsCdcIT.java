package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.parametres.VersionParametreDto;
import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Escalade;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Rh;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Stock;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migration 0021 (lot 1 / 1c, D7) : les valeurs du CDC §13.4 qui diffèrent de l'existant sont
 * programmées au 1er du mois suivant avec le marqueur {@code PROPOSITION_CDC} ; les valeurs lues
 * aujourd'hui ne changent pas ; une proposition annulée par la Direction n'est jamais recréée.
 */
class PropositionsCdcIT extends SecuriteITBase {

    /** Valeurs appliquées avant 1c, toujours lues aujourd'hui. */
    private static final Map<String, Object> AUJOURDHUI = Map.of(
            Rh.TOLERANCE_RETARD_MINUTES, 15L,
            Stock.DORMANCE, "P6M",
            Stock.ECART_INVENTAIRE_DEFAUT_PCT, 5.0,
            Escalade.DELAI_ABSENCE, 60L);

    @Autowired private PropositionsCdcMigration migration;
    @Autowired private ParametreService parametres;

    @BeforeEach
    void sansProposition() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").in(PropositionsCdcMigration.PROPOSITIONS.keySet())
                .and("origine").is(OrigineVersion.PROPOSITION_CDC.name())), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(PropositionsCdcMigration.ID)), "migration_rapports");
        PropositionsCdcMigration.PROPOSITIONS.keySet().forEach(parametres::invalider);
    }

    @Test
    void valeurs_du_jour_inchangees_propositions_au_premier_du_mois_suivant() throws Exception {
        migration.executer();

        LocalDate aujourdhui = parametres.aujourdhui();
        LocalDate effet = YearMonth.from(aujourdhui).plusMonths(1).atDay(1);
        AUJOURDHUI.forEach((cle, valeur) ->
                assertThat(parametres.valeurA(cle, aujourdhui)).as(cle).isEqualTo(valeur));
        PropositionsCdcMigration.PROPOSITIONS.forEach((cle, valeur) -> {
            assertThat(parametres.valeurA(cle, effet)).as(cle).isEqualTo(valeur);
            VersionParametreDto proposee = parametres.versions(cle).stream()
                    .filter(v -> v.origine() == OrigineVersion.PROPOSITION_CDC).findFirst().orElseThrow();
            assertThat(proposee.statut()).isEqualTo("FUTURE");
            assertThat(proposee.dateEffet()).isEqualTo(effet);
            assertThat(proposee.motif()).contains("CDC §13.4");
        });

        // Le marqueur est lisible par l'API (étiquette « proposée (CDC §13.4), à confirmer » du front).
        mockMvc.perform(avec(get("/api/parametres/{cle}/versions", Stock.DORMANCE), jetonSuperAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.origine == 'PROPOSITION_CDC')].valeur").value("P90D"));
    }

    @Test
    void une_proposition_annulee_n_est_jamais_recreee() {
        migration.executer();
        VersionParametreDto proposee = parametres.versions(Rh.TOLERANCE_RETARD_MINUTES).stream()
                .filter(v -> v.origine() == OrigineVersion.PROPOSITION_CDC).findFirst().orElseThrow();
        com.example.Pointage_Cleanic.config.AuthentificationTest.connecterSuperAdmin(mongoTemplate);
        try {
            parametres.annuler(proposee.id(), "La Direction garde 15 minutes");
        } finally {
            com.example.Pointage_Cleanic.config.AuthentificationTest.deconnecter();
        }

        migration.executer();

        assertThat(parametres.versions(Rh.TOLERANCE_RETARD_MINUTES).stream()
                .filter(v -> v.origine() == OrigineVersion.PROPOSITION_CDC)).singleElement()
                .satisfies(v -> assertThat(v.statut()).isEqualTo("ANNULEE"));
        assertThat(parametres.valeurA(Rh.TOLERANCE_RETARD_MINUTES, proposee.dateEffet())).isEqualTo(15L);
    }
}
