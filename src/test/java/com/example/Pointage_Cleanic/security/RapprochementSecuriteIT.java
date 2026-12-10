package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import org.bson.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code RapprochementSecuriteIT} du plan (lot 1 / 1d, B6), chaîne de sécurité réelle :
 * {@code /api/parametres/rapprochements/comptes} en lecture avec LECTURE sur
 * {@code parametres.utilisateurs}, décision avec VALIDATION seulement (SAISIE ne suffit pas) ; un
 * profil d'un autre module (RH) est refusé. Garde-fous (consigne du 10/12) : une décision sur un
 * compte DIRECTION ou ADMIN est réservée à DIRECTION, quelle que soit l'action (403
 * {@code RESERVE_DIRECTION}) ; personne ne décide pour son propre compte (403 {@code AUTO_MODIFICATION}).
 */
class RapprochementSecuriteIT extends SecuriteITBase {

    private static final String BASE = "/api/parametres/rapprochements/comptes";
    private static final String CORPS = "{\"action\":\"TECHNIQUE\",\"motif\":\"Essai des droits d'accès\"}";

    @Test
    void lecture_avec_lecture_decision_avec_validation() throws Exception {
        String lecteur = jetonCompte("lecteur.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.SAISIE), Set.of());
        String validateur = jetonCompte("validateur.securite.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.VALIDATION), Set.of());
        String rh = jetonCompte("rh.rapprochement@exemple.test",
                Map.of("rh.dossierEmploye", NiveauDroit.TOUT), Set.of());

        // Liste : 401 sans jeton, 403 sans droit ou avec un autre module, 200 en lecture
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(avec(get(BASE), jetonSansDroit())).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), rh)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), lecteur)).andExpect(status().isOk());

        // Décision : 401 sans jeton ; 403 en lecture, en saisie, avec un autre module ; accès en validation
        mockMvc.perform(post(BASE + "/inconnu/decider").contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isUnauthorized());
        for (String refuse : new String[]{lecteur, saisie, rh, jetonSansDroit()}) {
            mockMvc.perform(avec(post(BASE + "/inconnu/decider"), refuse).contentType(MediaType.APPLICATION_JSON).content(CORPS))
                    .andExpect(status().isForbidden());
        }
        int statut = mockMvc.perform(avec(post(BASE + "/inconnu/decider"), validateur)
                .contentType(MediaType.APPLICATION_JSON).content(CORPS)).andReturn().getResponse().getStatus();
        assertThat(statut).as("validateur : le droit passe, le cas inconnu donne 404").isEqualTo(404);
    }

    @Test
    void decision_sur_un_compte_direction_ou_admin_reservee_a_direction() throws Exception {
        fiche("sec-f1");
        fiche("sec-f2");
        String casDirection = casCompte(compteARelier("sec-rk-dir", "dir.arelier@exemple.test", profil(Profil.DIRECTION)));
        String casAdmin = casCompte(compteARelier("sec-rk-adm", "adm.arelier@exemple.test", profil(Profil.ADMIN)));
        String validateur = jetonCompte("validateur.dir.rapprochement@exemple.test",
                Map.of("parametres.utilisateurs", NiveauDroit.VALIDATION), Set.of());
        String admin = jetonAdmin();
        String date = java.time.LocalDate.now().plusMonths(1).toString();
        List<String> corps = List.of(
                "{\"action\":\"LIER\",\"employeId\":\"sec-f1\",\"motif\":\"Essai hors du profil Direction\"}",
                "{\"action\":\"EXTERNE\",\"dateExpiration\":\"" + date + "\",\"motif\":\"Essai hors du profil Direction\"}",
                "{\"action\":\"TECHNIQUE\",\"motif\":\"Essai hors du profil Direction\"}");
        for (String cas : List.of(casDirection, casAdmin)) {
            for (String auteur : List.of(validateur, admin)) {
                for (String c : corps) {
                    mockMvc.perform(avec(post(BASE + "/{id}/decider", cas), auteur).contentType(MediaType.APPLICATION_JSON).content(c))
                            .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("RESERVE_DIRECTION"));
                }
            }
        }
        assertThat(mongoTemplate.findById("sec-rk-dir", Compte.class).isARelier()).isTrue();
        // Un compte DIRECTION tranche
        String directrice = jetonDirectrice();
        mockMvc.perform(avec(post(BASE + "/{id}/decider", casDirection), directrice).contentType(MediaType.APPLICATION_JSON)
                .content(corps.get(0))).andExpect(status().isOk());
        mockMvc.perform(avec(post(BASE + "/{id}/decider", casAdmin), directrice).contentType(MediaType.APPLICATION_JSON)
                .content(corps.get(2))).andExpect(status().isOk());
    }

    @Test
    void personne_ne_decide_pour_son_propre_compte() throws Exception {
        fiche("sec-f3");
        Profil validation = profilDeTest(Map.of("parametres.utilisateurs", NiveauDroit.VALIDATION), Set.of());
        Compte moi = compteARelier("sec-rk-moi", "moi.securite.rapprochement@exemple.test", validation);
        String cas = casCompte(moi);
        serviceDroits.invaliderTout();
        for (String c : List.of("{\"action\":\"LIER\",\"employeId\":\"sec-f3\",\"motif\":\"Je me rattache moi-même\"}",
                "{\"action\":\"TECHNIQUE\",\"motif\":\"Je me range moi-même\"}")) {
            mockMvc.perform(avec(post(BASE + "/{id}/decider", cas), jeton(moi)).contentType(MediaType.APPLICATION_JSON).content(c))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("AUTO_MODIFICATION"));
        }
        // Même un compte DIRECTION ne décide pas pour lui-même
        Compte dir = compteARelier("sec-rk-moi-dir", "moi.dir.rapprochement@exemple.test", profil(Profil.DIRECTION), profil(Profil.ADMIN));
        String casDir = casCompte(dir);
        mockMvc.perform(avec(post(BASE + "/{id}/decider", casDir), jeton(dir)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"TECHNIQUE\",\"motif\":\"Je me range moi-même\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("AUTO_MODIFICATION"));
    }

    private void fiche(String id) {
        mongoTemplate.getCollection("dossiers_employes").deleteOne(new Document("_id", id));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", id).append("matricule", id)
                .append("nom", "Nom").append("prenom", "Prenom").append("statut", "ACTIF").append("version", 0L));
    }

    private Compte compteARelier(String id, String email, Profil... profils) {
        mongoTemplate.remove(new Query(Criteria.where("objetId").is(id)), Rapprochement.class);
        return mongoTemplate.save(Compte.builder().id(id).type(TypeCompte.INTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, null)).prenom("Ancien").nom("Compte").motDePasseHash("x")
                .profilIds(new ArrayList<>(java.util.Arrays.stream(profils).map(Profil::getId).toList()))
                .perimetre(new Compte.Perimetre()).actif(true).mustChangePassword(false).aRelier(true)
                .creeLe(Instant.now()).build());
    }

    private String casCompte(Compte c) {
        return mongoTemplate.insert(Rapprochement.builder().nature(NatureRapprochement.COMPTE).collectionObjet("comptes")
                .objetId(c.getId()).migrationId("essai").motif("AUCUNE_FICHE").statut(StatutRapprochement.A_TRAITER)
                .creeLe(Instant.now()).build()).getId();
    }
}
