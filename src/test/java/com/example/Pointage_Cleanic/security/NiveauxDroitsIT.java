package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Niveaux de droits (lot 1 / 1g, D9) : LECTURE refusée en écriture, SAISIE refusée en validation,
 * VALIDATION refusée en annulation, TOUT autorise l'annulation ; {@code module.*} ; et
 * {@code GET /api/moi/droits}, seule source des droits pour le front.
 */
class NiveauxDroitsIT extends SecuriteITBase {

    private int statut(MockHttpServletRequestBuilder req, String jeton) throws Exception {
        return mockMvc.perform(avec(req, jeton)).andReturn().getResponse().getStatus();
    }

    private String niveau(String cle, NiveauDroit n) {
        return jetonCompte("niveau." + cle + "." + n + "@cleanic.sn", Map.of(cle, n), Set.of());
    }

    @Test
    void lecture_refusee_en_ecriture() throws Exception {
        assertThat(statut(delete("/api/stock/chantiers/inconnu"), niveau("stock.chantiers", NiveauDroit.LECTURE))).isEqualTo(403);
        assertThat(statut(delete("/api/stock/chantiers/inconnu"), niveau("stock.chantiers", NiveauDroit.SAISIE))).isNotIn(401, 403);
    }

    @Test
    void saisie_refusee_en_validation() throws Exception {
        assertThat(statut(post("/api/stock/chantiers/inconnu/cloture"), niveau("stock.chantiers", NiveauDroit.SAISIE))).isEqualTo(403);
        assertThat(statut(post("/api/stock/chantiers/inconnu/cloture"), niveau("stock.chantiers", NiveauDroit.VALIDATION)))
                .isNotIn(401, 403);
    }

    @Test
    void tout_autorise_l_annulation_d_une_piece_validee() throws Exception {
        MockHttpServletRequestBuilder annuler = post("/api/stock/bons-entree/inconnu/annuler")
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Erreur de saisie sur le bon\"}");
        assertThat(statut(annuler, niveau("stock.bonsEntree", NiveauDroit.VALIDATION))).isEqualTo(403);
        assertThat(statut(post("/api/stock/bons-entree/inconnu/annuler").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motif\":\"Erreur de saisie sur le bon\"}"),
                niveau("stock.bonsEntree", NiveauDroit.TOUT))).isNotIn(401, 403);
    }

    @Test
    void joker_de_module_au_niveau_de_la_requete() throws Exception {
        String lecture = niveau("stock.valeurStock", NiveauDroit.LECTURE);
        assertThat(statut(get("/api/stock/categories/racines"), lecture)).isEqualTo(200);
    }

    @Test
    void moi_droits_renvoie_niveaux_sensibles_et_inactivite() throws Exception {
        assertThat(mockMvc.perform(get("/api/moi/droits")).andReturn().getResponse().getStatus()).isEqualTo(401);
        String jeton = jetonCompte("moi.droits@cleanic.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE),
                Set.of(com.example.Pointage_Cleanic.Enum.comptes.DroitSensible.PRIX_ACHAT));
        JsonNode moi = objectMapper.readTree(mockMvc.perform(avec(get("/api/moi/droits"), jeton))
                .andReturn().getResponse().getContentAsString());
        assertThat(moi.get("droits").get("stock.catalogue").asText()).isEqualTo("SAISIE");
        assertThat(moi.get("droits").has("rh.dossierEmploye")).as("AUCUN : absent").isFalse();
        assertThat(moi.get("sensibles").toString()).contains("PRIX_ACHAT");
        assertThat(moi.get("inactiviteMinutes").asLong()).isEqualTo(30);
        assertThat(moi.get("compte").get("email").asText()).isEqualTo("moi.droits@cleanic.sn");
    }
}
