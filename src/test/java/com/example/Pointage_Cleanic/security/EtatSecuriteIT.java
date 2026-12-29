package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * État de la sécurité (lot 1 / 1k, B6) : fournisseur, double authentification demandée et
 * effective, comptes qui l'exigent, comptes sans numéro, comptes DIRECTION actifs avec numéro.
 * La base des tests est partagée : les comptes sont comptés par différence.
 */
class EtatSecuriteIT extends DoubleAuthentificationITBase {

    private static final String ROUTE = "/api/parametres/securite/etat";

    @Test
    void comptes_sans_numero_et_comptes_direction_avec_numero() throws Exception {
        JsonNode avant = etat(jetonAdmin());

        Compte sansNumero = compteAvec("etat.sansnumero@cleanic.sn", null, profil("COMPTABLE"));
        compteAvec("etat.direction@cleanic.sn", "+221770000401", profil(Profil.DIRECTION));
        Compte desactive = compteAvec("etat.direction.inactive@cleanic.sn", "+221770000402", profil(Profil.DIRECTION));
        desactive.setActif(false);
        mongoTemplate.save(desactive);
        compteAvec("etat.rh@cleanic.sn", null, profil("RESPONSABLE_RH"));

        JsonNode apres = etat(jetonAdmin());
        assertThat(apres.get("fournisseurSms").asText()).isEqualTo("factice");
        assertThat(apres.get("fournisseurDisponible").asBoolean()).isTrue();
        assertThat(apres.get("message").isNull()).isTrue();
        assertThat(apres.get("doubleAuthentificationDemandee").asBoolean()).isTrue();
        assertThat(apres.get("doubleAuthentificationEffective").asBoolean()).isTrue();
        assertThat(apres.get("raison").asText()).startsWith("Active");

        // COMPTABLE et DIRECTION exigent le second facteur ; RESPONSABLE_RH non ; un compte désactivé ne compte pas.
        assertThat(apres.get("comptesExigeant").asLong() - avant.get("comptesExigeant").asLong()).isEqualTo(2);
        assertThat(apres.get("comptesSansNumero").asLong() - avant.get("comptesSansNumero").asLong()).isEqualTo(1);
        assertThat(apres.get("comptesDirectionAvecNumero").asLong()
                - avant.get("comptesDirectionAvecNumero").asLong()).isEqualTo(1);
        assertThat(apres.get("sansNumero").toString()).contains(sansNumero.getId()).contains("COMPTABLE");
        assertThat(apres.get("conditionsBranchementReunies").asBoolean())
                .isEqualTo(apres.get("comptesSansNumero").asLong() == 0 && apres.get("comptesDirectionAvecNumero").asLong() >= 2);
        // Aucun numéro, même masqué.
        assertThat(apres.toString()).doesNotContain("770000401").doesNotContain("••");
    }

    @Test
    void conditions_de_branchement_reunies_avec_deux_direction_et_aucun_compte_sans_numero() throws Exception {
        compteAvec("etat.d1@cleanic.sn", "+221770000411", profil(Profil.DIRECTION));
        compteAvec("etat.d2@cleanic.sn", "+221770000412", profil(Profil.DIRECTION));
        JsonNode e = etat(jetonAdmin());
        assertThat(e.get("comptesDirectionAvecNumero").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(e.get("conditionsBranchementReunies").asBoolean())
                .isEqualTo(e.get("comptesSansNumero").asLong() == 0);
    }

    @Test
    void acces_401_403_et_lecture() throws Exception {
        assertThat(mockMvc.perform(get(ROUTE)).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(statut(jetonSansDroit())).isEqualTo(403);
        assertThat(statut(jetonCompte("etat.stock@cleanic.sn", Map.of("stock.catalogue", NiveauDroit.TOUT), Set.of())))
                .isEqualTo(403);
        assertThat(statut(jetonCompte("etat.supervision@cleanic.sn",
                Map.of("parametres.supervision", NiveauDroit.LECTURE), Set.of()))).isEqualTo(200);
        assertThat(statut(jetonCompte("etat.utilisateurs@cleanic.sn",
                Map.of("parametres.utilisateurs", NiveauDroit.LECTURE), Set.of()))).isEqualTo(200);
        assertThat(statut(jetonDirectrice())).isEqualTo(200);
    }

    private JsonNode etat(String jeton) throws Exception {
        MockHttpServletResponse r = mockMvc.perform(avec(get(ROUTE), jeton)).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        return json(r);
    }

    private int statut(String jeton) throws Exception {
        return mockMvc.perform(avec(get(ROUTE), jeton)).andReturn().getResponse().getStatus();
    }
}
