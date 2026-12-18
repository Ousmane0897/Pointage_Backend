package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Référentiel fournisseur vu des autres modules (lot 1 / 1f, critère 3), sécurité active : un
 * fournisseur tenu par les Finances se choisit dans le bon d'entrée et l'article (Stock), et dans
 * la réception chimie ({@code /api/referentiels/fournisseurs}). Les écritures par identifiant sont
 * vérifiées par {@code TiersStockIT} (Stock) et, en B6, par la réception chimie.
 */
class ReferentielFournisseurIT extends SecuriteITBase {

    private static final String PREFIXE = "RefFrs IT ";

    private String fournisseurId;

    @BeforeEach
    void preparer() {
        nettoyer();
        fournisseurId = mongoTemplate.insert(Fournisseur.builder().code("REFFRS-1").raisonSociale(PREFIXE + "Senchimie")
                .raisonSocialeNormalisee("reffrs it senchimie").actif(true).build()).getId();
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("raisonSociale").regex("^" + PREFIXE)), Fournisseur.class);
    }

    @Test
    void stock_et_chimie_choisissent_un_fournisseur_dans_le_referentiel() throws Exception {
        Map<String, String> lecteurs = Map.of(
                "Bons d'entrée", jetonCompte("be.reffrs-it@cleanic.sn", Map.of("stock.bonsEntree", NiveauDroit.SAISIE), Set.of()),
                "Catalogue", jetonCompte("cat.reffrs-it@cleanic.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of()),
                "Chimie", jetonCompte("chimie.reffrs-it@cleanic.sn",
                        Map.of("productionChimie.matieresPremieres", NiveauDroit.SAISIE), Set.of()),
                "Finances", jetonCompte("fin.reffrs-it@cleanic.sn", Map.of("finances.fournisseurs", NiveauDroit.LECTURE), Set.of()));
        for (Map.Entry<String, String> l : lecteurs.entrySet()) {
            MvcResult r = mockMvc.perform(avec(get("/api/referentiels/fournisseurs").param("q", "Senchimie"), l.getValue()))
                    .andReturn();
            assertThat(r.getResponse().getStatus()).as(l.getKey()).isEqualTo(200);
            JsonNode contenu = objectMapper.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("content");
            assertThat(contenu.findValuesAsText("id")).as(l.getKey()).contains(fournisseurId);
            assertThat(mockMvc.perform(avec(get("/api/referentiels/fournisseurs/{id}", fournisseurId), l.getValue()))
                    .andReturn().getResponse().getStatus()).as(l.getKey() + " par id").isEqualTo(200);
        }

        assertThat(mockMvc.perform(get("/api/referentiels/fournisseurs")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(avec(get("/api/referentiels/fournisseurs"), jetonAdmin())).andReturn().getResponse().getStatus())
                .as("ADMIN seul : aucun module consommateur").isEqualTo(403);
    }
}
