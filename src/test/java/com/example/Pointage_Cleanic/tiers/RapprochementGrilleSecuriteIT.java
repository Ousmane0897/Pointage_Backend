package com.example.Pointage_Cleanic.tiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * « Cas à trancher » des champs de paie des grilles (lot 1 / 1f, migration 0052), sécurité active :
 * lecture en LECTURE, décision en VALIDATION sur {@code rh.grilleSalariale} ; la route ne se confond
 * pas avec {@code GET /api/paie/grille-salariale/{id}}.
 */
class RapprochementGrilleSecuriteIT extends SecuriteITBase {

    private static final String URL = "/api/paie/grille-salariale/rapprochements";
    private static final String DECISION = "{\"action\":\"IGNORER\",\"motif\":\"Valeur périmée, ignorée\"}";

    @Test
    void lecture_en_lecture_decision_en_validation() throws Exception {
        assertThat(statut(get(URL), null)).isEqualTo(401);
        String lecteur = jetonCompte("lect.grille.rapp-it@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie.grille.rapp-it@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.SAISIE), Set.of());
        String valideur = jetonCompte("valid.grille.rapp-it@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.VALIDATION), Set.of());
        String bulletin = jetonCompte("bulletin.grille.rapp-it@cleanic.sn", Map.of("rh.calculBulletin", NiveauDroit.TOUT), Set.of());

        assertThat(statut(get(URL), lecteur)).as("liste en LECTURE").isEqualTo(200);
        assertThat(statut(get(URL), bulletin)).as("calcul du bulletin seul").isEqualTo(403);
        assertThat(statut(get(URL), jetonAdmin())).as("ADMIN seul").isEqualTo(403);
        assertThat(statut(get(URL + "/{id}", "cas-inconnu"), lecteur)).isEqualTo(404);
        assertThat(statut(decider(), lecteur)).as("décision en LECTURE").isEqualTo(403);
        assertThat(statut(decider(), saisie)).as("décision en SAISIE").isEqualTo(403);
        assertThat(statut(decider(), valideur)).as("décision en VALIDATION : cas inconnu").isEqualTo(404);
    }

    private MockHttpServletRequestBuilder decider() {
        return post(URL + "/{id}/decider", "cas-inconnu").contentType(MediaType.APPLICATION_JSON).content(DECISION);
    }

    private int statut(MockHttpServletRequestBuilder req, String jeton) throws Exception {
        return mockMvc.perform(jeton == null ? req : avec(req, jeton)).andReturn().getResponse().getStatus();
    }
}
