package com.example.Pointage_Cleanic.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.Enum.terrain.NiveauEscalade;
import com.example.Pointage_Cleanic.Enum.terrain.StatutAlerte;
import com.example.Pointage_Cleanic.Enum.terrain.TypeAlerteTerrain;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain;
import com.example.Pointage_Cleanic.migrations.EcrivainParametresMigration;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.notifications.CanalAppConsommateur;
import com.example.Pointage_Cleanic.services.notifications.TypesNotification;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Notifications;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.sms.FournisseurSmsFactice;
import com.example.Pointage_Cleanic.services.terrain.AlerteService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Notifications persistées et multicanal (lot 1 / 1k, D14) : un événement produit une notification
 * par compte destinataire, poussée en STOMP au <b>principal = identifiant du compte</b>, Stock et
 * Terrain ; lu / non lu, tout lu, isolation entre comptes ; canaux par paramètre daté.
 */
class NotificationsIT extends NotificationsITBase {

    @Autowired AlerteService alerteService;
    @Autowired EcrivainParametresMigration ecrivain;
    @Autowired ParametreService parametreService;
    @Autowired FournisseurSmsFactice factice;

    @Test
    void la_soumission_notifie_les_gestionnaires_sauf_l_auteur_et_pousse_au_compte() {
        Compte valideur = gestionnaire("notif.valideur@cleanic.sn");
        Compte auteur = gestionnaire("notif.auteur@cleanic.sn");
        Compte magasinier = magasinier("notif.magasinier@cleanic.sn");
        bon("bon-soumis", magasinier);

        publierBon(TypesEvenement.PIECE_SOUMISE, "bon-soumis", auteur, null);
        traiterTout();

        List<Notification> recues = notificationsDe(valideur);
        assertThat(recues).hasSize(1);
        Notification n = recues.get(0);
        assertThat(n.getType()).isEqualTo(TypesNotification.BON_SOUMIS);
        assertThat(n.getTitre()).isEqualTo("Bon d'entrée soumis");
        assertThat(n.getLien()).isEqualTo("/admin/stock-v2/controle-mouvements/bons-entree/bon-soumis");
        assertThat(n.isLue()).isFalse();
        assertThat(n.getCanaux()).containsOnlyKeys(CanalNotification.APP);
        assertThat(n.getCanaux().get(CanalNotification.APP).getStatut()).isEqualTo(StatutCanal.ENVOYE);
        assertThat(notificationsDe(auteur)).isEmpty();
        assertThat(notificationsDe(magasinier)).isEmpty();

        verify(messagingTemplate).convertAndSendToUser(eq(valideur.getId()), eq(CanalAppConsommateur.FILE), any());
        verify(messagingTemplate, never()).convertAndSendToUser(eq(auteur.getId()), any(), any());
        // La diffusion des bons reste sur son topic.
        verify(messagingTemplate, atLeastOnce()).convertAndSend(eq("/topic/stock-validations"), any(Object.class));
    }

    @Test
    void un_refus_notifie_le_createur_mais_pas_ses_propres_actions() {
        Compte createur = magasinier("notif.createur@cleanic.sn");
        Compte valideur = gestionnaire("notif.refus@cleanic.sn");
        bon("bon-refuse", createur);

        publierBon(TypesEvenement.PIECE_REFUSEE, "bon-refuse", valideur, "quantité erronée");
        publierBon(TypesEvenement.PIECE_REPRISE, "bon-refuse", createur, null);
        traiterTout();

        List<Notification> recues = notificationsDe(createur);
        assertThat(recues).extracting(Notification::getType).containsExactly(TypesNotification.BON_REFUSE);
        assertThat(recues.get(0).getMessage()).contains("quantité erronée");
        verify(messagingTemplate).convertAndSendToUser(eq(createur.getId()), eq(CanalAppConsommateur.FILE), any());
    }

    @Test
    void lu_non_lu_tout_lu_et_isolation_entre_comptes() throws Exception {
        Compte valideur = gestionnaire("notif.lecture@cleanic.sn");
        Compte autre = gestionnaire("notif.autre@cleanic.sn");
        String jeton = jeton(valideur);
        bon("bon-l1", null);
        bon("bon-l2", null);
        publierBon(TypesEvenement.PIECE_SOUMISE, "bon-l1", null, null);
        publierBon(TypesEvenement.PIECE_SOUMISE, "bon-l2", null, null);
        traiterTout();

        assertThat(json(appel(get("/api/moi/notifications/non-lues/nombre"), jeton)).get("nombre").asLong()).isEqualTo(2);
        JsonNode page = json(appel(get("/api/moi/notifications"), jeton));
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        String id = page.get("content").get(0).get("id").asText();
        assertThat(page.toString()).doesNotContain("canaux");

        // Un autre compte ne voit pas, ne marque pas : 404.
        assertThat(appel(post("/api/moi/notifications/" + id + "/lue"), jeton(autre)).getStatus()).isEqualTo(404);

        MockHttpServletResponse lue = appel(post("/api/moi/notifications/" + id + "/lue"), jeton);
        assertThat(lue.getStatus()).isEqualTo(200);
        assertThat(json(lue).get("lue").asBoolean()).isTrue();
        assertThat(json(appel(get("/api/moi/notifications?nonLues=true"), jeton)).get("totalElements").asLong()).isEqualTo(1);
        // Idempotent.
        assertThat(appel(post("/api/moi/notifications/" + id + "/lue"), jeton).getStatus()).isEqualTo(200);

        assertThat(json(appel(post("/api/moi/notifications/tout-lu"), jeton)).get("marquees").asLong()).isEqualTo(1);
        assertThat(json(appel(get("/api/moi/notifications/non-lues/nombre"), jeton)).get("nombre").asLong()).isZero();
        // L'autre compte garde ses propres notifications non lues.
        assertThat(json(appel(get("/api/moi/notifications/non-lues/nombre"), jeton(autre))).get("nombre").asLong()).isEqualTo(2);

        assertThat(mockMvc.perform(get("/api/moi/notifications")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void une_alerte_terrain_notifie_le_compte_destinataire() {
        Compte superviseur = compte("notif.superviseur@cleanic.sn", profil("RESPONSABLE_EXPLOITATION"));
        AlerteTerrain a = mongoTemplate.save(AlerteTerrain.builder()
                .type(TypeAlerteTerrain.RETARD).niveauActuel(NiveauEscalade.SUPERVISEUR).statut(StatutAlerte.OUVERTE)
                .employeNom("Agent Essai").siteNom("Site Essai")
                .destinataireActuelId(superviseur.getId())
                .dateDetection(LocalDateTime.now()).createdAt(LocalDateTime.now()).updatedAt(LocalDateTime.now())
                .build());

        alerteService.traiter(a.getId(), "agent arrivé");
        traiterTout();

        List<Notification> recues = notificationsDe(superviseur);
        assertThat(recues).extracting(Notification::getType).contains(TypesNotification.ALERTE_TERRAIN_RESOLUE);
        Notification n = recues.stream().filter(x -> x.getType().equals(TypesNotification.ALERTE_TERRAIN_RESOLUE))
                .findFirst().orElseThrow();
        assertThat(n.getObjet().getId()).isEqualTo(a.getId());
        verify(messagingTemplate).convertAndSendToUser(eq(superviseur.getId()), eq(CanalAppConsommateur.FILE), any());
        verify(messagingTemplate, atLeastOnce()).convertAndSend(eq("/topic/alertes-terrain"), any(Object.class));
    }

    @Test
    void les_canaux_suivent_le_parametre_date() {
        Compte avecNumero = gestionnaire("notif.sms@cleanic.sn");
        mongoTemplate.updateMulti(Query.query(Criteria.where("identifiants.telephone").is("+221770000501")),
                new org.springframework.data.mongodb.core.query.Update().unset("identifiants.telephone"), Compte.class);
        avecNumero.getIdentifiants().setTelephone("+221770000501");
        mongoTemplate.save(avecNumero);
        Compte sansNumero = gestionnaire("notif.sanssms@cleanic.sn");
        factice.vider();
        try {
            ecrivain.ecrire(Notifications.CANAUX, Map.of(TypesNotification.BON_SOUMIS, List.of("APP", "SMS"),
                            TypesNotification.BON_VALIDE, List.of()),
                    LocalDate.of(2000, 1, 1), OrigineVersion.MIGRATION, "essai des canaux");
            bon("bon-sms", sansNumero);
            publierBon(TypesEvenement.PIECE_SOUMISE, "bon-sms", null, null);
            publierBon(TypesEvenement.PIECE_VALIDEE, "bon-sms", null, null);
            traiterTout();

            Notification n = notificationsDe(avecNumero).get(0);
            assertThat(n.getCanaux().get(CanalNotification.SMS).getStatut()).isEqualTo(StatutCanal.ENVOYE);
            assertThat(factice.dernierPour("+221770000501")).isPresent();
            assertThat(factice.dernierPour("+221770000501").get().message()).contains("Bon d'entrée soumis");
            Notification sans = notificationsDe(sansNumero).stream()
                    .filter(x -> x.getType().equals(TypesNotification.BON_SOUMIS)).findFirst().orElseThrow();
            assertThat(sans.getCanaux().get(CanalNotification.SMS).getStatut()).isEqualTo(StatutCanal.SANS_ADRESSE);
            // BON_VALIDE coupé (liste vide) : le créateur ne reçoit rien.
            assertThat(notificationsDe(sansNumero)).extracting(Notification::getType).doesNotContain(TypesNotification.BON_VALIDE);
            // Le texte du SMS n'est pas journalisé dans sms_envoyes.
            assertThat(mongoTemplate.getCollection("sms_envoyes").find().first().toJson()).doesNotContain("soumis");
        } finally {
            mongoTemplate.remove(Query.query(Criteria.where("cle").is(Notifications.CANAUX)), Parametre.class);
            parametreService.invalider(Notifications.CANAUX);
        }
    }

    // ─── Outils ─────────────────────────────────────────────────────────────────────────────

    private MockHttpServletResponse appel(MockHttpServletRequestBuilder req, String jeton) throws Exception {
        return mockMvc.perform(avec(req, jeton)).andReturn().getResponse();
    }

    private JsonNode json(MockHttpServletResponse r) throws Exception {
        return objectMapper.readTree(r.getContentAsString(StandardCharsets.UTF_8));
    }
}
