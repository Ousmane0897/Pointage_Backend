package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import com.example.Pointage_Cleanic.services.sms.FournisseurSmsFactice;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Procédure d'urgence du prestataire (correction 2 du 28/12, annexe 1k de {@code basculement-v3.md}) :
 * la Directrice a perdu son téléphone ; {@code SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE=false} dans
 * {@code .env}, redémarrage du service, sans écriture en base. Propriété à {@code false} (contexte
 * par défaut), faux fournisseur disponible : la Directrice obtient son jeton avec son seul mot de
 * passe, et la connexion est journalisée.
 */
class UrgenceDoubleAuthentificationIT extends SecuriteITBase {

    @Autowired PasswordEncoder passwordEncoder;
    @Autowired FournisseurSmsFactice factice;

    @Test
    void propriete_a_false_la_directrice_se_connecte_par_mot_de_passe() throws Exception {
        mongoTemplate.remove(new Query(), TentativeConnexion.class);
        mongoTemplate.remove(new Query(), EntreeAcces.class);
        factice.vider();
        mongoTemplate.updateMulti(new Query(org.springframework.data.mongodb.core.query.Criteria
                        .where("identifiants.telephone").is("+221770000201")),
                new org.springframework.data.mongodb.core.query.Update().unset("identifiants.telephone"), Compte.class);
        Compte c = compte("directrice.urgence@cleanic.sn", profil(Profil.DIRECTION), profil(Profil.ADMIN));
        c.setMotDePasseHash(passwordEncoder.encode("MotDePasse-1"));
        c.getIdentifiants().setTelephone("+221770000201");
        c.setDoubleAuthentification(true);
        mongoTemplate.save(c);

        MockHttpServletResponse r = mockMvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "email", "directrice.urgence@cleanic.sn", "password", "MotDePasse-1"))))
                .andReturn().getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(r.getContentAsString()).get("token").asText()).isNotBlank();
        assertThat(factice.messages()).as("aucun SMS").isEmpty();
        assertThat(mongoTemplate.findAll(EntreeAcces.class)).extracting(EntreeAcces::getType)
                .contains(TypeEvenementAcces.CONNEXION_REUSSIE);
    }
}
