package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.parametres.ElementListe;
import com.example.Pointage_Cleanic.migrations.ListesChoixInitialesMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Listes de choix (lot 1 / 1c, D7), sécurité active : date de début passée refusée (422), code
 * unique dans sa liste (409), clôture datée et motivée, éléments proposés à une date, audit,
 * listes initiales du CDC rejouables sans effet. Lecture par module, écriture super-admin.
 */
class ListeChoixServiceIT extends SecuriteITBase {

    private static final String MODES = "entreprise.modesPaiement";
    private static final String FAMILLES = "stock.famillesArticles";

    @Autowired private ListeChoixService service;
    @Autowired private ListesChoixInitialesMigration initiales;

    /**
     * Les listes de départ (0023) servent aux autres tests (familles d'articles, 1e) : on les
     * remet après chaque test, la base Testcontainers étant partagée.
     */
    @org.junit.jupiter.api.AfterEach
    void remettreListesDeDepart() {
        mongoTemplate.remove(new Query(), ElementListe.class);
        initiales.executer();
    }

    @BeforeEach
    void vider() {
        mongoTemplate.remove(new Query(), ElementListe.class);
        mongoTemplate.remove(Query.query(Criteria.where("objetType").is("LISTE_CHOIX")), EntreeAudit.class);
        mongoTemplate.remove(Query.query(Criteria.where("migrationId").is(ListesChoixInitialesMigration.ID)),
                "migration_rapports");
    }

    @Test
    void listes_initiales_du_cdc_rejouables() {
        initiales.executer();
        initiales.executer();

        assertThat(service.liste(MODES, service.aujourdhui()).elements())
                .extracting(e -> e.code()).containsExactly("WAVE", "ORANGE_MONEY", "VIREMENT", "ESPECES");
        assertThat(service.liste(FAMILLES, null).elements()).hasSize(6)
                .allSatisfy(e -> assertThat(e.attributs()).containsKey("compteComptable"));
        assertThat(service.liste("stock.typesMagasin", null).elements()).hasSize(3);
        assertThat(service.liste("entreprise.motifsAnnulation", null).elements()).isEmpty();
        assertThat(mongoTemplate.count(Query.query(Criteria.where("migrationId").is(ListesChoixInitialesMigration.ID)),
                "migration_rapports")).isEqualTo(1);
    }

    @Test
    void ajout_date_passee_422_doublon_409_cloture_datee() throws Exception {
        String admin = jetonSuperAdmin();
        LocalDate aujourdhui = service.aujourdhui();

        mockMvc.perform(avec(post("/api/listes-choix/{l}/elements", MODES), admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"CHEQUE\",\"libelle\":\"Chèque\",\"dateDebut\":\"" + aujourdhui.minusDays(1) + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("DATE_EFFET_PASSEE"));

        String reponse = mockMvc.perform(avec(post("/api/listes-choix/{l}/elements", MODES), admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"cheque\",\"libelle\":\"Chèque\",\"ordre\":50}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CHEQUE"))
                .andExpect(jsonPath("$.statut").value("PROPOSE"))
                .andReturn().getResponse().getContentAsString();
        String id = objectMapper.readTree(reponse).get("id").asText();

        mockMvc.perform(avec(post("/api/listes-choix/{l}/elements", MODES), admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"CHEQUE\",\"libelle\":\"Autre\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOUBLON"));

        mockMvc.perform(avec(put("/api/listes-choix/elements/{id}", id), admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"Chèque bancaire\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.libelle").value("Chèque bancaire"));

        LocalDate fin = aujourdhui.plusDays(5);
        mockMvc.perform(avec(post("/api/listes-choix/elements/{id}/cloturer", id), admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateFin\":\"" + fin + "\",\"motif\":\"Plus accepté par la banque\"}"))
                .andExpect(status().isOk());
        assertThat(service.liste(MODES, fin.minusDays(1)).elements()).extracting(e -> e.code()).contains("CHEQUE");
        assertThat(service.liste(MODES, fin).elements()).extracting(e -> e.code()).doesNotContain("CHEQUE");

        mockMvc.perform(avec(post("/api/listes-choix/elements/{id}/cloturer", id), admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Seconde clôture refusée\"}"))
                .andExpect(status().isConflict());

        assertThat(mongoTemplate.count(Query.query(Criteria.where("objetType").is("LISTE_CHOIX")), EntreeAudit.class))
                .isEqualTo(3); // création, modification, clôture
    }

    @Test
    void attribut_inconnu_et_code_invalide_refuses() throws Exception {
        mockMvc.perform(avec(post("/api/listes-choix/{l}/elements", FAMILLES), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"CHIMIE\",\"libelle\":\"Chimie\",\"attributs\":{\"couleur\":\"rouge\"}}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(avec(post("/api/listes-choix/{l}/elements", FAMILLES), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"é é\",\"libelle\":\"Code invalide\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void lecture_par_module_ecriture_super_admin() throws Exception {
        String stock = "{\"stock\":{\"catalogue\":true}}";
        verifierAcces(() -> get("/api/listes-choix").param("module", "stock"), stock);
        verifierAcces(() -> get("/api/listes-choix/{l}", FAMILLES), stock);
        mockMvc.perform(avec(get("/api/listes-choix/{l}", MODES), jetonSansDroit())).andExpect(status().isOk());
        mockMvc.perform(avec(get("/api/listes-choix").param("module", "rh"), jetonAvec(stock)))
                .andExpect(status().isForbidden());

        mockMvc.perform(avec(post("/api/listes-choix/{l}/elements", FAMILLES), jetonAvec(stock))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"X\",\"libelle\":\"X\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(post("/api/listes-choix/elements/inconnu/cloturer"), jetonAvec(stock)))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(put("/api/listes-choix/elements/inconnu"), jetonAvec(stock))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"libelle\":\"X\"}"))
                .andExpect(status().isForbidden());
    }
}
