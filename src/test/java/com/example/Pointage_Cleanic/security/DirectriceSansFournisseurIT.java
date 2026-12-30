package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import com.example.Pointage_Cleanic.services.comptes.PolitiqueDoubleAuthentification;
import com.example.Pointage_Cleanic.services.sms.FournisseurSms;
import com.example.Pointage_Cleanic.services.sms.FournisseurSmsAucun;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Production sans fournisseur SMS réel (décision du 28/12) : la double authentification est demandée
 * mais aucun fournisseur n'est disponible ({@code aucun}, défaut en prod). <b>La Directrice n'est
 * jamais bloquée</b> : elle obtient son jeton par mot de passe, même sans numéro, et le journal des
 * accès inscrit {@code DEUXIEME_FACTEUR_INDISPONIBLE}.
 */
@TestPropertySource(properties = {
        "securite.double-authentification.active=true",
        "sms.fournisseur=aucun"
})
class DirectriceSansFournisseurIT extends SecuriteITBase {

    @Autowired PasswordEncoder passwordEncoder;
    @Autowired FournisseurSms fournisseur;
    @Autowired PolitiqueDoubleAuthentification politique;

    @Test
    void la_directrice_obtient_son_jeton_par_mot_de_passe() throws Exception {
        assertThat(fournisseur).isInstanceOf(FournisseurSmsAucun.class);
        assertThat(politique.demandee()).isTrue();
        assertThat(politique.effective()).isFalse();
        mongoTemplate.remove(new Query(), TentativeConnexion.class);
        mongoTemplate.remove(new Query(), EntreeAcces.class);
        Compte c = compte("directrice.sansfournisseur@cleanic.sn", profil(Profil.DIRECTION), profil(Profil.ADMIN));
        c.setMotDePasseHash(passwordEncoder.encode("MotDePasse-1"));
        c.setDoubleAuthentification(true);
        mongoTemplate.save(c);

        MockHttpServletResponse r = mockMvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "email", "directrice.sansfournisseur@cleanic.sn", "password", "MotDePasse-1"))))
                .andReturn().getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(r.getContentAsString()).get("token").asText()).isNotBlank();
        assertThat(mongoTemplate.findAll(EntreeAcces.class)).extracting(EntreeAcces::getType)
                .contains(TypeEvenementAcces.DEUXIEME_FACTEUR_INDISPONIBLE, TypeEvenementAcces.CONNEXION_REUSSIE);
    }

    @Test
    void la_route_des_sms_de_developpement_n_existe_pas_sans_le_faux_fournisseur() throws Exception {
        int statut = mockMvc.perform(avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/developpement/sms"), jetonDirectrice()))
                .andReturn().getResponse().getStatus();
        assertThat(statut).isEqualTo(404);
    }

    @Test
    void sans_fournisseur_le_titulaire_enregistre_son_numero_sans_code() throws Exception {
        mongoTemplate.remove(new Query(), TentativeConnexion.class);
        mongoTemplate.updateMulti(new Query(org.springframework.data.mongodb.core.query.Criteria
                        .where("identifiants.telephone").is("+221770000311")),
                new org.springframework.data.mongodb.core.query.Update().unset("identifiants.telephone"), Compte.class);
        Compte c = compte("titulaire.sansfournisseur@cleanic.sn", profil("COMPTABLE"));
        c.setMotDePasseHash(passwordEncoder.encode("MotDePasse-1"));
        mongoTemplate.save(c);

        MockHttpServletResponse r = mockMvc.perform(avec(post("/api/moi/telephone-securite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("motDePasse", "MotDePasse-1",
                                "telephone", "770000311"))), jeton(c)))
                .andReturn().getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .get("verificationParSms").asBoolean()).isFalse();
        assertThat(mongoTemplate.findById(c.getId(), Compte.class).getIdentifiants().getTelephone())
                .isEqualTo("+221770000311");
    }

    @Test
    void l_etat_de_securite_le_dit_clairement() throws Exception {
        MockHttpServletResponse r = mockMvc.perform(avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/parametres/securite/etat"), jetonAdmin())).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        com.fasterxml.jackson.databind.JsonNode e = objectMapper.readTree(r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(e.get("fournisseurSms").asText()).isEqualTo("aucun");
        assertThat(e.get("fournisseurDisponible").asBoolean()).isFalse();
        assertThat(e.get("message").asText()).isEqualTo(com.example.Pointage_Cleanic.services.sms.EtatSms.MESSAGE_INDISPONIBLE);
        assertThat(e.get("doubleAuthentificationDemandee").asBoolean()).isTrue();
        assertThat(e.get("doubleAuthentificationEffective").asBoolean()).isFalse();
        assertThat(e.get("conditionsBranchementReunies").asBoolean()).isFalse();
    }
}
