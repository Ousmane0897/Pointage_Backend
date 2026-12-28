package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.comptes.CodeUsageUnique;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.services.comptes.LimiteurDeuxiemeFacteur;
import com.example.Pointage_Cleanic.services.sms.FournisseurSmsFactice;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Contexte de test avec la double authentification <b>demandée</b> et le faux fournisseur SMS
 * (lot 1 / 1k) : aides de connexion, lecture du code dans la mémoire du faux fournisseur.
 */
@TestPropertySource(properties = "securite.double-authentification.active=true")
abstract class DoubleAuthentificationITBase extends SecuriteITBase {

    static final String MDP = "MotDePasse-1";
    static final String NUMERO_DIRECTRICE = "+221770000101";
    static final Pattern CODE = Pattern.compile("code est (\\d{6})");

    @Autowired PasswordEncoder passwordEncoder;
    @Autowired FournisseurSmsFactice factice;
    @Autowired LimiteurDeuxiemeFacteur limiteur;

    @BeforeEach
    void preparerDoubleAuthentification() {
        mongoTemplate.remove(new Query(), TentativeConnexion.class);
        mongoTemplate.remove(new Query(), EntreeAcces.class);
        mongoTemplate.remove(new Query(), SmsEnvoye.class);
        mongoTemplate.remove(new Query(), CodeUsageUnique.class);
        factice.vider();
        limiteur.reinitialiser();
    }

    /** Compte avec mot de passe, profils et numéro du second facteur (null = aucun). */
    Compte compteAvec(String email, String telephone, Profil... profils) {
        if (telephone != null) {
            // Index unique telephone_unique (1g) : le numéro est libéré par les comptes d'autres tests.
            mongoTemplate.updateMulti(new Query(org.springframework.data.mongodb.core.query.Criteria
                            .where("identifiants.telephone").is(telephone)),
                    new org.springframework.data.mongodb.core.query.Update().unset("identifiants.telephone"),
                    Compte.class);
        }
        Compte c = compte(email, profils);
        c.setMotDePasseHash(passwordEncoder.encode(MDP));
        c.getIdentifiants().setTelephone(telephone);
        c.setDoubleAuthentification(true);
        return mongoTemplate.save(c);
    }

    MockHttpServletResponse connexion(String email) throws Exception {
        return mockMvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", MDP))))
                .andReturn().getResponse();
    }

    MockHttpServletResponse code(String defi, String code) throws Exception {
        return mockMvc.perform(post("/api/login/deuxieme-facteur").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("defi", defi, "code", code))))
                .andReturn().getResponse();
    }

    MockHttpServletResponse renvoi(String defi) throws Exception {
        return mockMvc.perform(post("/api/login/deuxieme-facteur/renvoyer").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("defi", defi))))
                .andReturn().getResponse();
    }

    JsonNode json(MockHttpServletResponse r) throws Exception {
        return objectMapper.readTree(r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Dernier code reçu par ce numéro (mémoire du faux fournisseur). */
    String dernierCode(String numero) {
        String message = factice.dernierPour(numero).orElseThrow().message();
        Matcher m = CODE.matcher(message);
        if (!m.find()) {
            throw new IllegalStateException("aucun code dans le dernier SMS");
        }
        return m.group(1);
    }

    /** Un code différent du vrai. */
    static String autreCode(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    List<TypeEvenementAcces> types() {
        return mongoTemplate.findAll(EntreeAcces.class).stream().map(EntreeAcces::getType).toList();
    }
}
