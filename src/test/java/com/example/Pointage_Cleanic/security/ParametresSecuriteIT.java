package com.example.Pointage_Cleanic.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Paramètres datés (lot 1 / 1c) avec la chaîne de sécurité réelle :
 * <ul>
 *   <li>lecture du catalogue et des valeurs d'un module : droit du module (Stock lit Stock, pas
 *       RH) ; l'identité de l'entreprise est lisible par tout compte actif ;</li>
 *   <li>historique, programmation, annulation : super-admin seulement (droit
 *       {@code parametres.seuils} branché en 1g).</li>
 * </ul>
 */
class ParametresSecuriteIT extends SecuriteITBase {

    private static final String STOCK = "{\"stock\":{\"catalogue\":true}}";

    @Test
    void lecture_reservee_aux_comptes_du_module() throws Exception {
        verifierAcces(() -> get("/api/parametres/valeurs").param("module", "stock"), STOCK);
        verifierAcces(() -> get("/api/parametres/catalogue").param("module", "stock"), STOCK);

        mockMvc.perform(avec(get("/api/parametres/valeurs").param("module", "rh"), jetonAvec(STOCK)))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(get("/api/parametres/valeurs").param("module", "entreprise"), jetonSansDroit()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/parametres/valeurs").param("module", "entreprise"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(avec(get("/api/parametres/valeurs").param("module", "inconnu"), jetonSuperAdmin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void saisie_reservee_au_super_admin() throws Exception {
        String corps = "{\"valeur\":1,\"dateEffet\":\"2099-01-01\",\"motif\":\"Motif de l'essai\"}";
        mockMvc.perform(post("/api/parametres/stock.cle.inconnue/versions")
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(avec(post("/api/parametres/stock.cle.inconnue/versions"), jetonAvec(STOCK))
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(post("/api/parametres/stock.cle.inconnue/versions"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isNotFound());

        mockMvc.perform(avec(get("/api/parametres/stock.cle.inconnue/versions"), jetonAvec(STOCK)))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(post("/api/parametres/versions/inconnue/annuler"), jetonAvec(STOCK)))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(post("/api/parametres/versions/inconnue/annuler"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Motif de l'essai\"}"))
                .andExpect(status().isNotFound());
    }
}
