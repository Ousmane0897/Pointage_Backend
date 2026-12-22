package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * « Cas à trancher » des tiers (lot 1 / 1f, reprises 0049 et 0050), sécurité active : lecture en
 * LECTURE, décision en VALIDATION sur {@code commercial.clients} (clients) ou
 * {@code finances.fournisseurs} (fournisseurs) ; un module ne tranche pas les cas de l'autre.
 */
class RapprochementTiersSecuriteIT extends SecuriteITBase {

    private static final String DECISION = "{\"action\":\"DISTINCTS\",\"motif\":\"Deux sociétés distinctes\"}";

    @Test
    void lecture_en_lecture_decision_en_validation_chacun_son_ecran() throws Exception {
        verifier("/api/commercial/rapprochements", "commercial.clients", "finances.fournisseurs", "cli");
        verifier("/api/finances/rapprochements", "finances.fournisseurs", "commercial.clients", "frs");
    }

    private void verifier(String url, String droit, String autreModule, String suffixe) throws Exception {
        assertThat(statut(get(url), null)).isEqualTo(401);
        String lecteur = jetonCompte("lect." + suffixe + ".rapp-it@cleanic.sn", Map.of(droit, NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie." + suffixe + ".rapp-it@cleanic.sn", Map.of(droit, NiveauDroit.SAISIE), Set.of());
        String valideur = jetonCompte("valid." + suffixe + ".rapp-it@cleanic.sn", Map.of(droit, NiveauDroit.VALIDATION), Set.of());
        String autre = jetonCompte("autre." + suffixe + ".rapp-it@cleanic.sn", Map.of(autreModule, NiveauDroit.TOUT), Set.of());

        assertThat(statut(get(url), lecteur)).as(url + " lecture").isEqualTo(200);
        assertThat(statut(get(url), autre)).as(url + " autre module").isEqualTo(403);
        assertThat(statut(get(url), jetonAdmin())).as(url + " ADMIN seul").isEqualTo(403);
        assertThat(statut(decider(url), lecteur)).as(url + " décision en LECTURE").isEqualTo(403);
        assertThat(statut(decider(url), saisie)).as(url + " décision en SAISIE").isEqualTo(403);
        assertThat(statut(decider(url), autre)).as(url + " décision depuis l'autre module").isEqualTo(403);
        assertThat(statut(decider(url), valideur)).as(url + " décision en VALIDATION : cas inconnu").isEqualTo(404);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder decider(String url) {
        return post(url + "/{id}/decider", "cas-inconnu").contentType(MediaType.APPLICATION_JSON).content(DECISION);
    }

    private int statut(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String jeton)
            throws Exception {
        return mockMvc.perform(jeton == null ? req : avec(req, jeton)).andReturn().getResponse().getStatus();
    }
}
