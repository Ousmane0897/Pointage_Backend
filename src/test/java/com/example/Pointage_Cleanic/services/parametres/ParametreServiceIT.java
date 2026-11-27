package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.Enum.parametres.TypeParametre;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.migrations.EcrivainParametresMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Paramètres datés sur une vraie base, sécurité active (lot 1 / 1c, D7) : par l'API, une date
 * d'effet passée est refusée (422) ; par l'écrivain des migrations, elle est acceptée. Écriture
 * auditée, cache invalidé, doublon (cle, dateEffet) refusé, version atteinte immuable (409).
 */
@Import(ParametreServiceIT.CatalogueDeTest.class)
class ParametreServiceIT extends SecuriteITBase {

    static final String CLE = "stock.essai.seuilPct";

    @TestConfiguration
    static class CatalogueDeTest {
        @Bean
        @Primary
        CatalogueParametres catalogueDeTest() {
            // Le catalogue réel (lu par les ChangeUnits au démarrage), plus une clé d'essai.
            List<DefinitionParametre> definitions = new java.util.ArrayList<>(DefinitionsParametres.toutes());
            definitions.add(DefinitionParametre.de(CLE, "stock", TypeParametre.DECIMAL)
                    .libelle("Seuil d'essai").unite("%").bornes(0.0, 100.0).defaut(20.0).construire());
            return new CatalogueParametres(definitions);
        }
    }

    @Autowired private ParametreService service;
    @Autowired private EcrivainParametresMigration ecrivain;

    @BeforeEach
    void vider() {
        // Seulement la clé d'essai : la base est partagée par les contextes de test.
        mongoTemplate.remove(Query.query(Criteria.where("cle").is(CLE)), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("objetType").is("PARAMETRE").and("numero").is(CLE)),
                EntreeAudit.class);
        service.invalider(CLE);
    }

    private String corps(Object valeur, LocalDate date, String motif) throws Exception {
        return objectMapper.writeValueAsString(Map.of("valeur", valeur, "dateEffet", date.toString(), "motif", motif));
    }

    @Test
    void date_effet_passee_refusee_par_l_api_acceptee_par_une_migration() throws Exception {
        LocalDate hier = service.aujourdhui().minusDays(1);

        mockMvc.perform(avec(post("/api/parametres/{cle}/versions", CLE), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(30, hier, "Correction rétroactive")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("DATE_EFFET_PASSEE"));
        assertThat(mongoTemplate.count(Query.query(Criteria.where("cle").is(CLE)), Parametre.class)).isZero();

        assertThat(ecrivain.ecrire(CLE, 30, hier, OrigineVersion.MIGRATION, "Reprise de l'existant")).isTrue();
        assertThat(ecrivain.ecrire(CLE, 30, hier, OrigineVersion.MIGRATION, "Reprise de l'existant")).isFalse();
        assertThat(service.decimalA(CLE, service.aujourdhui())).isEqualTo(30.0);
        assertThat(service.versions(CLE)).singleElement().satisfies(v -> {
            assertThat(v.saisiPar()).isEqualTo(EcrivainParametresMigration.AUTEUR);
            assertThat(v.origine()).isEqualTo(OrigineVersion.MIGRATION);
            assertThat(v.statut()).isEqualTo("EN_VIGUEUR");
        });
    }

    @Test
    void programmation_auditee_cache_invalide_et_doublon_409() throws Exception {
        LocalDate demain = service.aujourdhui().plusDays(1);
        assertThat(service.decimalA(CLE, demain)).isEqualTo(20.0); // remplit le cache

        mockMvc.perform(avec(post("/api/parametres/{cle}/versions", CLE), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(25, demain, "Nouveau seuil validé")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("FUTURE"))
                .andExpect(jsonPath("$.origine").value("SAISIE"));

        assertThat(service.decimalA(CLE, demain)).isEqualTo(25.0);
        assertThat(mongoTemplate.count(Query.query(Criteria.where("objetType").is("PARAMETRE")
                .and("numero").is(CLE).and("action").is("PARAMETRE")), EntreeAudit.class)).isEqualTo(1);

        mockMvc.perform(avec(post("/api/parametres/{cle}/versions", CLE), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(26, demain, "Même date une seconde fois")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOUBLON"));

        mockMvc.perform(avec(get("/api/parametres/valeurs").param("module", "stock")
                        .param("date", demain.toString()), jetonSuperAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['" + CLE + "']").value(25.0));
    }

    @Test
    void annulation_d_une_version_future_puis_date_liberee() throws Exception {
        LocalDate demain = service.aujourdhui().plusDays(1);
        var v = service.programmer(CLE, 25, demain, "Nouveau seuil à tester");

        mockMvc.perform(avec(post("/api/parametres/versions/{id}/annuler", v.id()), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Décision reportée\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ANNULEE"));
        assertThat(service.decimalA(CLE, demain)).isEqualTo(20.0);
        assertThat(mongoTemplate.count(Query.query(Criteria.where("objetType").is("PARAMETRE")
                .and("numero").is(CLE).and("action").is("ANNULATION")), EntreeAudit.class)).isEqualTo(1);

        // L'index unique ne porte que sur les versions non annulées : la date est de nouveau libre.
        service.programmer(CLE, 27, demain, "Nouvelle proposition au même jour");
        assertThat(service.decimalA(CLE, demain)).isEqualTo(27.0);

        var aujourdhui = service.programmer(CLE, 22, service.aujourdhui(), "Applicable tout de suite");
        mockMvc.perform(avec(post("/api/parametres/versions/{id}/annuler", aujourdhui.id()), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Trop tard pour annuler\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("VERSION_EN_VIGUEUR"));
    }
}
