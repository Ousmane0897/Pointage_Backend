package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Gestion des comptes (lot 0, C2, porté en 1g sur {@code /api/parametres/comptes}) : réservée au
 * droit {@code parametres.utilisateurs} (profil ADMIN) ; un compte désactivé ou supprimé après
 * l'émission de son jeton est refusé tout de suite.
 */
class GestionComptesSecuriteIT extends SecuriteITBase {

    @Test
    void sans_jeton_401() throws Exception {
        mockMvc.perform(get("/api/parametres/comptes")).andExpect(status().isUnauthorized());
    }

    @Test
    void compte_sans_le_droit_utilisateurs_403() throws Exception {
        mockMvc.perform(avec(get("/api/parametres/comptes"), jetonSansDroit())).andExpect(status().isForbidden());
        mockMvc.perform(avec(get("/api/parametres/comptes"),
                jetonUtilisateur("rh.complet@cleanic.sn", "RH", "{\"rh\":{\"dossierEmploye\":true}}", true)))
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_et_directrice_lisent_les_comptes() throws Exception {
        mockMvc.perform(avec(get("/api/parametres/comptes"), jetonAdmin())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].motDePasseHash").doesNotExist());
        mockMvc.perform(avec(get("/api/parametres/comptes"), jetonDirectrice())).andExpect(status().isOk());
    }

    /** Le jeton ne survit pas à une désactivation : refus immédiat, même sur une route sans droit. */
    @Test
    void compte_desactive_avec_jeton_valide_403() throws Exception {
        String jeton = jetonUtilisateur("desactive.test@cleanic.sn", "RH", "{\"admin\":true}", false);
        mockMvc.perform(avec(get("/api/parametres/comptes"), jeton))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("COMPTE_DESACTIVE"));
        mockMvc.perform(avec(get("/api/temps-presences/jours-feries"), jeton))
                .andExpect(status().isForbidden());
    }

    /** Compte supprimé après émission du jeton : 401 (et non 500). */
    @Test
    void compte_supprime_avec_jeton_valide_401() throws Exception {
        String jeton = jetonSansDroit();
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").is("sans.droit.test@cleanic.sn")), Compte.class);
        serviceDroits.invaliderTout();
        mockMvc.perform(avec(get("/api/parametres/comptes"), jeton)).andExpect(status().isUnauthorized());
    }

    /** Les anciennes routes {@code /api/superadmin} n'existent plus. */
    @Test
    void anciennes_routes_superadmin_absentes() throws Exception {
        int statut = mockMvc.perform(avec(get("/api/superadmin"), jetonDirectrice())).andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(statut).isIn(404, 405);
    }
}
