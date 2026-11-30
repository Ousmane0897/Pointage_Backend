package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.RoleAdmin;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** C4 — paie : bulletins, paramètres, grille salariale, déclarations sociales. */
class DroitsPaieSecuriteIT extends SecuriteITBase {

    private static final String AUTRE_RH = "{\"rh\":{\"formations\":true}}";
    private static final String AUTRE_MODULE = "{\"stock\":{\"catalogue\":true},\"dashboard\":true}";

    @Test
    void grille_salariale() throws Exception {
        verifierAcces(() -> get("/api/paie/grille-salariale"),
                "{\"rh\":{\"grilleSalariale\":true}}", AUTRE_RH, AUTRE_MODULE);
        verifierAcces(() -> post("/api/paie/grille-salariale").contentType(MediaType.APPLICATION_JSON).content("{}"),
                "{\"rh\":{\"grilleSalariale\":true}}", AUTRE_RH, "{\"rh\":{\"calculBulletin\":true}}");
    }

    @Test
    void bulletins() throws Exception {
        verifierAcces(() -> get("/api/paie/bulletins"),
                "{\"rh\":{\"calculBulletin\":true}}", AUTRE_RH, AUTRE_MODULE);
        verifierAcces(() -> get("/api/paie/bulletins/historique").param("employeId", "e1").param("annee", "2026"),
                "{\"rh\":{\"historiquePaies\":true}}", AUTRE_RH);
        verifierAcces(() -> post("/api/paie/bulletins/calculer").contentType(MediaType.APPLICATION_JSON).content("{}"),
                "{\"rh\":{\"calculBulletin\":true}}", "{\"rh\":{\"historiquePaies\":true}}", AUTRE_MODULE);
    }

    @Test
    void declarations_sociales() throws Exception {
        verifierAcces(() -> get("/api/paie/declarations-sociales"),
                "{\"rh\":{\"declarations\":true}}", AUTRE_RH, AUTRE_MODULE);
    }

    @Test
    void parametres_paie() throws Exception {
        verifierAcces(() -> get("/api/paie/parametres"),
                "{\"rh\":{\"declarations\":true}}", AUTRE_RH, AUTRE_MODULE);
        // Lot 1 / 1c : une nouvelle version des paramètres de paie est réservée au super-admin
        // (droit parametres.seuils en 1g), même pour un compte qui a le drapeau calculBulletin.
        String corps = "{\"valeurs\":{},\"dateEffet\":\"2099-01-01\",\"motif\":\"Motif de l'essai\"}";
        mockMvc.perform(put("/api/paie/parametres").contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isUnauthorized());
        for (String refuse : new String[]{"{\"rh\":{\"calculBulletin\":true}}", "{\"rh\":{\"declarations\":true}}", AUTRE_MODULE}) {
            mockMvc.perform(avec(put("/api/paie/parametres"), jetonAvec(refuse))
                            .contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isForbidden());
        }
        int statut = mockMvc.perform(avec(put("/api/paie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(statut).isNotIn(401, 403);
    }

    /** Rôle RH : accès à tout le RH sans drapeau explicite (comme LoginService.accesRh du front). */
    @Test
    void role_rh_sans_drapeau_accede_a_la_paie() throws Exception {
        String jeton = jetonUtilisateur("role.rh@cleanic.sn", RoleAdmin.RH, null, true);
        mockMvc.perform(avec(get("/api/paie/bulletins"), jeton)).andExpect(status().isOk());
    }

    @Test
    void superadmin_accede_a_la_paie() throws Exception {
        mockMvc.perform(avec(get("/api/paie/grille-salariale"), jetonSuperAdmin())).andExpect(status().isOk());
    }
}
