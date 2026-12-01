package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Connexion (lot 1 / 1g, D6, F012) : {@code VerrouillageConnexionIT} et {@code ConnexionEmailInconnuIT}
 * du plan, réunis.
 *
 * <ul>
 *   <li>3 échecs : identifiant verrouillé (423), même avec le bon mot de passe ; journal ;</li>
 *   <li>e-mail inconnu : mêmes codes, même corps qu'un mauvais mot de passe, et même blocage ;</li>
 *   <li>compte désactivé : 403 {@code COMPTE_DESACTIVE} seulement après un mot de passe juste ;</li>
 *   <li>succès : jeton d'accès sans droits, cookie HttpOnly {@code pointic_rt}, journal.</li>
 * </ul>
 */
class ConnexionComptesIT extends SecuriteITBase {

    static final String EMAIL = "connexion.test@cleanic.sn";
    static final String MDP = "MotDePasse-1";

    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void compteAvecMotDePasse() {
        Compte c = compte(EMAIL);
        c.setMotDePasseHash(passwordEncoder.encode(MDP));
        mongoTemplate.save(c);
        mongoTemplate.remove(new Query(), TentativeConnexion.class);
        mongoTemplate.remove(new Query(), EntreeAcces.class);
    }

    MockHttpServletResponse connexion(String email, String mdp) throws Exception {
        return mockMvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", mdp))))
                .andReturn().getResponse();
    }

    @Test
    void connexion_reussie_jeton_court_et_cookie_httponly() throws Exception {
        MockHttpServletResponse r = connexion(" Connexion.Test@Cleanic.sn ", MDP);

        assertThat(r.getStatus()).isEqualTo(200);
        String jeton = objectMapper.readTree(r.getContentAsString()).get("token").asText();
        String charge = new String(java.util.Base64.getUrlDecoder().decode(jeton.split("\\.")[1]));
        assertThat(charge).contains("\"sub\":\"connexion.test@cleanic.sn\"").doesNotContain("modules").doesNotContain("role");
        String cookie = r.getHeader("Set-Cookie");
        assertThat(cookie).contains("pointic_rt=").contains("HttpOnly").contains("SameSite=Strict").contains("Path=/api/login");
        assertThat(types()).contains(TypeEvenementAcces.CONNEXION_REUSSIE);
        assertThat(mockMvc.perform(avec(get("/api/moi/droits"), jeton)).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void trois_echecs_verrouillent_meme_avec_le_bon_mot_de_passe() throws Exception {
        assertThat(connexion(EMAIL, "faux-1").getStatus()).isEqualTo(401);
        assertThat(connexion(EMAIL, "faux-2").getStatus()).isEqualTo(401);
        MockHttpServletResponse troisieme = connexion(EMAIL, "faux-3");
        assertThat(troisieme.getStatus()).isEqualTo(423);
        assertThat(troisieme.getContentAsString()).contains("COMPTE_VERROUILLE");

        assertThat(connexion(EMAIL, MDP).getStatus()).as("verrouillé, même avec le bon mot de passe").isEqualTo(423);
        assertThat(types()).contains(TypeEvenementAcces.CONNEXION_ECHOUEE, TypeEvenementAcces.VERROUILLAGE,
                TypeEvenementAcces.CONNEXION_COMPTE_VERROUILLE);
        assertThat(mongoTemplate.findAll(EntreeAcces.class)).allSatisfy(e ->
                assertThat(e.getIdentifiantSaisi()).as("jamais l'identifiant en clair").doesNotContain("connexion.test@"));
    }

    @Test
    void deverrouillage_apres_la_duree_de_blocage() throws Exception {
        for (int i = 0; i < 3; i++) {
            connexion(EMAIL, "faux");
        }
        TentativeConnexion t = mongoTemplate.findById(EMAIL, TentativeConnexion.class);
        t.setVerrouilleJusqua(java.time.Instant.now().minusSeconds(1));
        mongoTemplate.save(t);

        assertThat(connexion(EMAIL, MDP).getStatus()).isEqualTo(200);
    }

    @Test
    void email_inconnu_meme_parcours_qu_un_compte_existant() throws Exception {
        MockHttpServletResponse connu = connexion(EMAIL, "faux");
        MockHttpServletResponse inconnu = connexion("personne@cleanic.sn", "faux");

        assertThat(inconnu.getStatus()).isEqualTo(connu.getStatus()).isEqualTo(401);
        assertThat(inconnu.getContentAsString()).isEqualTo(connu.getContentAsString());

        connexion("personne@cleanic.sn", "faux");
        MockHttpServletResponse bloque = connexion("personne@cleanic.sn", "faux");
        assertThat(bloque.getStatus()).as("un identifiant inconnu est bloqué comme un autre").isEqualTo(423);
    }

    @Test
    void compte_desactive_refuse_apres_un_mot_de_passe_juste_seulement() throws Exception {
        Compte c = mongoTemplate.findOne(new Query(Criteria.where("identifiants.email").is(EMAIL)), Compte.class);
        c.setActif(false);
        mongoTemplate.save(c);

        MockHttpServletResponse faux = connexion(EMAIL, "faux");
        assertThat(faux.getStatus()).as("rien n'est révélé sans le bon mot de passe").isEqualTo(401);
        MockHttpServletResponse juste = connexion(EMAIL, MDP);
        assertThat(juste.getStatus()).isEqualTo(403);
        assertThat(juste.getContentAsString()).contains("COMPTE_DESACTIVE");
    }

    private List<TypeEvenementAcces> types() {
        return mongoTemplate.findAll(EntreeAcces.class).stream().map(EntreeAcces::getType).toList();
    }
}
