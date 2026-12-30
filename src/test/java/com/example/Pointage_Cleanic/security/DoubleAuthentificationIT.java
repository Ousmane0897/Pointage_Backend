package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.CodeUsageUnique;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Critère 1k « DoubleAuthentificationIT » (D9, CDC §14 ; règles du plan validé le 28/12, §4) : un
 * compte DIRECTION ou Finances n'obtient aucun jeton sans le code reçu par SMS ; code expiré refusé ;
 * 3 codes faux : refus et blocage. Plus : renvoi, limites d'envoi, défi rejoué, compte sans numéro.
 */
class DoubleAuthentificationIT extends DoubleAuthentificationITBase {

    static final String DIRECTRICE = "directrice.2fa@cleanic.sn";
    static final String FINANCES = "finances.2fa@cleanic.sn";

    @Test
    void direction_sans_le_code_pas_de_jeton_puis_jeton_avec_le_code() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION), profil(Profil.ADMIN));

        MockHttpServletResponse etape = connexion(DIRECTRICE);
        assertThat(etape.getStatus()).isEqualTo(202);
        JsonNode corps = json(etape);
        assertThat(corps.get("deuxiemeFacteurRequis").asBoolean()).isTrue();
        assertThat(corps.has("token")).as("aucun jeton avant le code").isFalse();
        assertThat(etape.getHeader("Set-Cookie")).as("aucun cookie avant le code").isNull();
        assertThat(corps.get("telephoneMasque").asText()).isEqualTo("+221 •• ••• •• 01");
        assertThat(corps.get("expireDansSecondes").asLong()).isEqualTo(300);
        assertThat(corps.get("delaiRenvoiSecondes").asLong()).as("délai daté de départ").isEqualTo(60);
        String defi = corps.get("defi").asText();
        assertThat(defi).hasSizeGreaterThanOrEqualTo(43);

        MockHttpServletResponse ok = code(defi, dernierCode(NUMERO_DIRECTRICE));
        assertThat(ok.getStatus()).isEqualTo(200);
        String jeton = json(ok).get("token").asText();
        assertThat(ok.getHeader("Set-Cookie")).contains("pointic_rt=").contains("HttpOnly");
        assertThat(mockMvc.perform(avec(get("/api/moi/droits"), jeton)).andReturn().getResponse().getStatus())
                .isEqualTo(200);
        assertThat(types()).contains(TypeEvenementAcces.DEUXIEME_FACTEUR_ENVOYE,
                TypeEvenementAcces.DEUXIEME_FACTEUR_REUSSI, TypeEvenementAcces.CONNEXION_REUSSIE);
    }

    @Test
    void finances_sans_le_code_pas_de_jeton() throws Exception {
        compteAvec(FINANCES, "+221770000102", profil("RESPONSABLE_FINANCES"));

        MockHttpServletResponse etape = connexion(FINANCES);
        assertThat(etape.getStatus()).isEqualTo(202);
        assertThat(json(etape).has("token")).isFalse();
        assertThat(code(json(etape).get("defi").asText(), autreCode(dernierCode("+221770000102"))).getStatus())
                .isEqualTo(401);
    }

    @Test
    void un_compte_sans_profil_qui_l_exige_se_connecte_directement() throws Exception {
        compteAvec("rh.2fa@cleanic.sn", "+221770000103", profil("RESPONSABLE_RH"));
        MockHttpServletResponse r = connexion("rh.2fa@cleanic.sn");
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(json(r).get("token").asText()).isNotBlank();
        assertThat(factice.messages()).isEmpty();
    }

    @Test
    void trois_codes_faux_refus_puis_blocage() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        String defi = json(connexion(DIRECTRICE)).get("defi").asText();
        String faux = autreCode(dernierCode(NUMERO_DIRECTRICE));

        MockHttpServletResponse premier = code(defi, faux);
        assertThat(premier.getStatus()).isEqualTo(401);
        assertThat(premier.getContentAsString()).contains("CODE_INVALIDE");
        assertThat(code(defi, faux).getStatus()).isEqualTo(401);
        MockHttpServletResponse troisieme = code(defi, faux);
        assertThat(troisieme.getStatus()).isEqualTo(423);
        assertThat(troisieme.getContentAsString()).contains("COMPTE_VERROUILLE");

        assertThat(code(defi, dernierCode(NUMERO_DIRECTRICE)).getStatus()).as("même le bon code").isNotEqualTo(200);
        assertThat(connexion(DIRECTRICE).getStatus()).as("identifiant verrouillé").isEqualTo(423);
        assertThat(types()).contains(TypeEvenementAcces.DEUXIEME_FACTEUR_ECHOUE, TypeEvenementAcces.VERROUILLAGE);
    }

    @Test
    void code_expire_refuse() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        String defi = json(connexion(DIRECTRICE)).get("defi").asText();
        String bon = dernierCode(NUMERO_DIRECTRICE);
        mongoTemplate.updateMulti(new Query(), new Update().set("valableJusqua", Instant.now().minusSeconds(1)),
                CodeUsageUnique.class);

        MockHttpServletResponse r = code(defi, bon);
        assertThat(r.getStatus()).isEqualTo(401);
        assertThat(r.getContentAsString()).contains("CODE_EXPIRE");
        assertThat(types()).contains(TypeEvenementAcces.DEUXIEME_FACTEUR_EXPIRE);
    }

    @Test
    void un_defi_ne_sert_qu_une_fois() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        String defi = json(connexion(DIRECTRICE)).get("defi").asText();
        String bon = dernierCode(NUMERO_DIRECTRICE);
        assertThat(code(defi, bon).getStatus()).isEqualTo(200);

        MockHttpServletResponse rejoue = code(defi, bon);
        assertThat(rejoue.getStatus()).isEqualTo(401);
        assertThat(rejoue.getContentAsString()).contains("DEFI_INVALIDE");
        assertThat(code("defi-invente", bon).getStatus()).isEqualTo(401);
    }

    @Test
    void renvoi_trop_rapproche_refuse_puis_nouveau_code_qui_remplace_l_ancien() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        String defi = json(connexion(DIRECTRICE)).get("defi").asText();
        String ancien = dernierCode(NUMERO_DIRECTRICE);

        MockHttpServletResponse tropTot = renvoi(defi);
        assertThat(tropTot.getStatus()).isEqualTo(429);
        assertThat(tropTot.getContentAsString()).contains("ENVOIS_LIMITES");

        // Le délai de renvoi (60 s) est écoulé.
        mongoTemplate.updateMulti(new Query(), new Update().set("le", Instant.now().minusSeconds(61)), SmsEnvoye.class);
        MockHttpServletResponse renvoye = renvoi(defi);
        assertThat(renvoye.getStatus()).isEqualTo(200);
        assertThat(json(renvoye).get("defi").asText()).isEqualTo(defi);
        String nouveau = dernierCode(NUMERO_DIRECTRICE);

        if (!nouveau.equals(ancien)) {
            assertThat(code(defi, ancien).getStatus()).as("l'ancien code ne vaut plus").isEqualTo(401);
        }
        assertThat(code(defi, nouveau).getStatus()).isEqualTo(200);
    }

    @Test
    void au_dela_de_cinq_envois_par_heure_plus_de_sms() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        for (int i = 0; i < 5; i++) {
            assertThat(connexion(DIRECTRICE).getStatus()).isEqualTo(202);
        }
        MockHttpServletResponse sixieme = connexion(DIRECTRICE);
        assertThat(sixieme.getStatus()).isEqualTo(429);
        assertThat(sixieme.getContentAsString()).contains("ENVOIS_LIMITES");
        assertThat(factice.messages()).hasSize(5);
        assertThat(types()).contains(TypeEvenementAcces.DEUXIEME_FACTEUR_LIMITE);
    }

    @Test
    void un_nouveau_code_a_la_connexion_invalide_l_etape_precedente() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        String premierDefi = json(connexion(DIRECTRICE)).get("defi").asText();
        String premierCode = dernierCode(NUMERO_DIRECTRICE);
        json(connexion(DIRECTRICE));

        assertThat(code(premierDefi, premierCode).getStatus()).isEqualTo(401);
    }

    @Test
    void compte_qui_l_exige_sans_numero_refuse() throws Exception {
        compteAvec(DIRECTRICE, null, profil(Profil.DIRECTION));
        MockHttpServletResponse r = connexion(DIRECTRICE);
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(r.getContentAsString()).contains("TELEPHONE_REQUIS");
        assertThat(json(r).has("token")).isFalse();
        assertThat(types()).contains(TypeEvenementAcces.TELEPHONE_REQUIS);
    }

    @Test
    void un_defi_d_un_autre_compte_ne_connecte_pas_ce_compte() throws Exception {
        compteAvec(DIRECTRICE, NUMERO_DIRECTRICE, profil(Profil.DIRECTION));
        compteAvec(FINANCES, "+221770000102", profil("RESPONSABLE_FINANCES"));
        String defiDirectrice = json(connexion(DIRECTRICE)).get("defi").asText();
        json(connexion(FINANCES));
        String codeFinances = dernierCode("+221770000102");

        assertThat(code(defiDirectrice, codeFinances).getStatus()).isEqualTo(401);
        assertThat(mongoTemplate.count(new Query(Criteria.where("expireLe").gt(new Date())), CodeUsageUnique.class))
                .isPositive();
    }
}
