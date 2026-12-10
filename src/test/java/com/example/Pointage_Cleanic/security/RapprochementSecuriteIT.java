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
 * {@code RapprochementSecuriteIT} du plan (lot 1 / 1d, B6), chaîne de sécurité réelle :
 * {@code /api/parametres/rapprochements/comptes} en lecture avec LECTURE sur
 * {@code parametres.utilisateurs}, décision avec VALIDATION seulement (SAISIE ne suffit pas) ; un
 * profil d'un autre module (RH) est refusé.
 */
class RapprochementSecuriteIT extends SecuriteITBase {

    private static final String BASE = "/api/parametres/rapprochements/comptes";
    private static final String CORPS = "{\"action\":\"TECHNIQUE\",\"motif\":\"Essai des droits d'accès\"}";

    @Test
    void lecture_avec_lecture_decision_avec_validation() throws Exception {
        String lecteur = jetonCompte("lecteur.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.SAISIE), Set.of());
        String validateur = jetonCompte("validateur.securite.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.VALIDATION), Set.of());
        String rh = jetonCompte("rh.rapprochement@exemple.test",
                Map.of("rh.dossierEmploye", NiveauDroit.TOUT), Set.of());

        // Liste : 401 sans jeton, 403 sans droit ou avec un autre module, 200 en lecture
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(avec(get(BASE), jetonSansDroit())).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), rh)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), lecteur)).andExpect(status().isOk());

        // Décision : 401 sans jeton ; 403 en lecture, en saisie, avec un autre module ; accès en validation
        mockMvc.perform(post(BASE + "/inconnu/decider").contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isUnauthorized());
        for (String refuse : new String[]{lecteur, saisie, rh, jetonSansDroit()}) {
            mockMvc.perform(avec(post(BASE + "/inconnu/decider"), refuse).contentType(MediaType.APPLICATION_JSON).content(CORPS))
                    .andExpect(status().isForbidden());
        }
        int statut = mockMvc.perform(avec(post(BASE + "/inconnu/decider"), validateur)
                .contentType(MediaType.APPLICATION_JSON).content(CORPS)).andReturn().getResponse().getStatus();
        assertThat(statut).as("validateur : le droit passe, le cas inconnu donne 404").isEqualTo(404);
    }
}
