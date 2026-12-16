package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * « Cas à trancher » du catalogue et magasins (lot 1 / 1e), chaîne de sécurité réelle : lecture des
 * cas avec LECTURE sur {@code stock.catalogue}, décision avec VALIDATION seulement (SAISIE ne suffit
 * pas, écart E4) ; magasins en lecture avec LECTURE, en écriture avec SAISIE ; référentiel des
 * magasins ouvert aux lecteurs d'articles.
 */
class RapprochementArticlesSecuriteIT extends SecuriteITBase {

    private static final String CAS = "/api/stock/catalogue/rapprochements";
    private static final String CORPS = "{\"action\":\"CREER\",\"motif\":\"Essai des droits d'accès\"}";

    @Test
    void cas_lus_en_lecture_decides_en_validation() throws Exception {
        String lecteur = jetonCompte("lecteur.catalogue.cas@exemple.test", Map.of("stock.catalogue", NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie.catalogue.cas@exemple.test", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of());
        String validateur = jetonCompte("validateur.catalogue.cas@exemple.test", Map.of("stock.catalogue", NiveauDroit.VALIDATION), Set.of());
        String rh = jetonCompte("rh.catalogue.cas@exemple.test", Map.of("rh.dossierEmploye", NiveauDroit.TOUT), Set.of());

        mockMvc.perform(get(CAS)).andExpect(status().isUnauthorized());
        mockMvc.perform(avec(get(CAS), rh)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(CAS), lecteur)).andExpect(status().isOk());

        for (String refuse : new String[]{lecteur, saisie, rh}) {
            mockMvc.perform(avec(post(CAS + "/inconnu/decider"), refuse).contentType(MediaType.APPLICATION_JSON).content(CORPS))
                    .andExpect(status().isForbidden());
        }
        int statut = mockMvc.perform(avec(post(CAS + "/inconnu/decider"), validateur)
                .contentType(MediaType.APPLICATION_JSON).content(CORPS)).andReturn().getResponse().getStatus();
        assertThat(statut).as("validateur : le droit passe, le cas inconnu donne 404").isEqualTo(404);
    }

    @Test
    void magasins_lus_en_lecture_ecrits_en_saisie() throws Exception {
        String lecteur = jetonCompte("lecteur.magasins@exemple.test", Map.of("stock.catalogue", NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie.magasins@exemple.test", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of());
        String chimie = jetonCompte("chimie.magasins@exemple.test", Map.of("productionChimie.ordresFabrication", NiveauDroit.LECTURE), Set.of());
        String corps = "{\"code\":\"MAG-SEC\",\"libelle\":\"Magasin essai\",\"type\":\"ATELIER\"}";

        mockMvc.perform(avec(get("/api/stock/magasins"), lecteur)).andExpect(status().isOk());
        mockMvc.perform(avec(get("/api/stock/magasins"), chimie)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get("/api/referentiels/magasins"), chimie)).andExpect(status().isOk());
        mockMvc.perform(avec(post("/api/stock/magasins"), lecteur).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(post("/api/stock/magasins"), saisie).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isCreated());
        mockMvc.perform(avec(post("/api/stock/magasins"), saisie).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isConflict());
        mongoTemplate.getCollection("magasins").deleteMany(new org.bson.Document("code", "MAG-SEC"));
    }
}
