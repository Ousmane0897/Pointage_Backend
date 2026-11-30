package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.rh.JourFerie;
import com.example.Pointage_Cleanic.services.rh.JourFerieService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Jours fériés (lot 1 / 1c) : plus de suppression, une annulation tracée et auditée, réservée
 * RH / super-admin ; le férié annulé reste en base et sort des calculs.
 */
class JoursFeriesAnnulationIT extends SecuriteITBase {

    private static final LocalDate DATE = LocalDate.of(2031, 8, 15);
    private static final String MOTIF = "{\"motif\":\"Saisi sur la mauvaise année\"}";

    @Autowired private JourFerieService service;

    private String id;

    @BeforeEach
    void unFerie() {
        mongoTemplate.remove(Query.query(Criteria.where("date").is(DATE)), JourFerie.class);
        id = mongoTemplate.insert(JourFerie.builder().date(DATE).libelle("Assomption").build()).getId();
    }

    @Test
    void annulation_tracee_auditee_et_ignoree_des_calculs() throws Exception {
        mockMvc.perform(avec(post("/api/temps-presences/jours-feries/{id}/annuler", id)
                        .contentType(MediaType.APPLICATION_JSON).content(MOTIF), jetonSuperAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annule").value(true))
                .andExpect(jsonPath("$.motifAnnulation").value("Saisi sur la mauvaise année"));

        JourFerie enBase = mongoTemplate.findById(id, JourFerie.class);
        assertThat(enBase).isNotNull();
        assertThat(enBase.estAnnule()).isTrue();
        assertThat(service.datesFeriees(DATE, DATE)).isEmpty();
        assertThat(mongoTemplate.count(Query.query(Criteria.where("objetType").is("JOUR_FERIE")
                .and("objetId").is(id).and("action").is("ANNULATION")), "journal_audit")).isEqualTo(1);

        // Deuxième annulation : conflit.
        mockMvc.perform(avec(post("/api/temps-presences/jours-feries/{id}/annuler", id)
                        .contentType(MediaType.APPLICATION_JSON).content(MOTIF), jetonSuperAdmin()))
                .andExpect(status().isConflict());
    }

    @Test
    void droits_et_suppression_retiree() throws Exception {
        mockMvc.perform(post("/api/temps-presences/jours-feries/{id}/annuler", id)
                        .contentType(MediaType.APPLICATION_JSON).content(MOTIF))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(avec(post("/api/temps-presences/jours-feries/{id}/annuler", id)
                        .contentType(MediaType.APPLICATION_JSON).content(MOTIF), jetonSansDroit()))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(delete("/api/temps-presences/jours-feries/{id}", id), jetonSuperAdmin()))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));

        assertThat(mongoTemplate.findById(id, JourFerie.class)).isNotNull();
    }
}
