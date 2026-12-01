package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.JetonRafraichissement;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Jeton de rafraîchissement (lot 1 / 1g, F018, décision C3) : rotation, deux onglets dans la
 * période de grâce (même successeur, pas de révocation), réutilisation après la grâce (famille
 * révoquée), inactivité mesurée avec sa marge, désactivation, déconnexion.
 */
class RafraichissementJetonIT extends SecuriteITBase {

    static final String EMAIL = "session.test@cleanic.sn";
    static final String MDP = "MotDePasse-1";

    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void compte() {
        Compte c = compte(EMAIL);
        c.setMotDePasseHash(passwordEncoder.encode(MDP));
        mongoTemplate.save(c);
        mongoTemplate.remove(new Query(Criteria.where("_id").is(EMAIL)), "tentatives_connexion");
    }

    String connexion() throws Exception {
        MockHttpServletResponse r = mockMvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", EMAIL, "password", MDP)))).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        return cookie(r);
    }

    MockHttpServletResponse rafraichir(String valeur) throws Exception {
        return mockMvc.perform(post("/api/login/rafraichir").cookie(new Cookie("pointic_rt", valeur))).andReturn().getResponse();
    }

    static String cookie(MockHttpServletResponse r) {
        String entete = r.getHeader("Set-Cookie");
        String v = entete.substring("pointic_rt=".length(), entete.indexOf(';'));
        return v;
    }

    @Test
    void rotation_nouveau_jeton_a_chaque_rafraichissement() throws Exception {
        String premier = connexion();
        MockHttpServletResponse r = rafraichir(premier);

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(r.getContentAsString()).get("token").asText()).isNotBlank();
        String second = cookie(r);
        assertThat(second).isNotEqualTo(premier);
        assertThat(rafraichir(second).getStatus()).isEqualTo(200);
    }

    @Test
    void deux_onglets_dans_la_grace_meme_successeur_sans_revocation() throws Exception {
        String premier = connexion();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<MockHttpServletResponse> onglet = () -> rafraichir(premier);
            Future<MockHttpServletResponse> a = pool.submit(onglet);
            Future<MockHttpServletResponse> b = pool.submit(onglet);
            MockHttpServletResponse ra = a.get();
            MockHttpServletResponse rb = b.get();
            assertThat(ra.getStatus()).isEqualTo(200);
            assertThat(rb.getStatus()).isEqualTo(200);
            assertThat(cookie(ra)).as("le même successeur pour les deux onglets").isEqualTo(cookie(rb));
            assertThat(rafraichir(cookie(ra)).getStatus()).as("famille non révoquée").isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void reutilisation_apres_la_grace_revoque_la_famille() throws Exception {
        String premier = connexion();
        String second = cookie(rafraichir(premier));
        // Le premier jeton a été utilisé il y a une minute : hors de la période de grâce (30 s).
        mongoTemplate.updateFirst(new Query(Criteria.where("utiliseLe").ne(null).and("compteId").is(compteId())),
                new Update().set("utiliseLe", Instant.now().minusSeconds(60)), JetonRafraichissement.class);

        assertThat(rafraichir(premier).getStatus()).isEqualTo(401);
        assertThat(rafraichir(second).getStatus()).as("toute la famille est révoquée").isEqualTo(401);
    }

    @Test
    void inactivite_au_dela_de_la_marge_refuse() throws Exception {
        String premier = connexion();
        // Inactivité 30 min + marge de la durée du jeton d'accès (15 min) : 46 min, refusé.
        mongoTemplate.updateMulti(new Query(Criteria.where("compteId").is(compteId())),
                new Update().set("derniereActivite", Instant.now().minusSeconds(46 * 60)), JetonRafraichissement.class);
        assertThat(rafraichir(premier).getStatus()).isEqualTo(401);
    }

    @Test
    void inactivite_dans_la_marge_accepte() throws Exception {
        String premier = connexion();
        // 40 min : au-delà des 30 min, mais dans la marge du jeton d'accès (utilisateur encore actif).
        mongoTemplate.updateMulti(new Query(Criteria.where("compteId").is(compteId())),
                new Update().set("derniereActivite", Instant.now().minusSeconds(40 * 60)), JetonRafraichissement.class);
        assertThat(rafraichir(premier).getStatus()).isEqualTo(200);
    }

    @Test
    void compte_desactive_refuse() throws Exception {
        String premier = connexion();
        Compte c = mongoTemplate.findOne(new Query(Criteria.where("identifiants.email").is(EMAIL)), Compte.class);
        c.setActif(false);
        mongoTemplate.save(c);
        assertThat(rafraichir(premier).getStatus()).isEqualTo(401);
    }

    @Test
    void deconnexion_revoque_la_session() throws Exception {
        String premier = connexion();
        assertThat(mockMvc.perform(post("/api/login/deconnexion").cookie(new Cookie("pointic_rt", premier)))
                .andReturn().getResponse().getStatus()).isEqualTo(204);
        assertThat(rafraichir(premier).getStatus()).isEqualTo(401);
    }

    @Test
    void sans_cookie_401() throws Exception {
        assertThat(mockMvc.perform(post("/api/login/rafraichir")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    private String compteId() {
        return mongoTemplate.findOne(new Query(Criteria.where("identifiants.email").is(EMAIL)), Compte.class).getId();
    }
}
