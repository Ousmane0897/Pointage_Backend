package com.example.Pointage_Cleanic.notifications;

import com.example.Pointage_Cleanic.Enum.evenements.StatutEvenement;
import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.notifications.TypesNotification;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Panne SMTP (lot 1 / 1k, D14, critère de 1k) : le mail de création d'un bon est le canal EMAIL de
 * la notification {@code BON_CREE}. La création du bon ne dépend pas du SMTP (seul l'événement est
 * écrit avec elle) ; un envoi en échec est réessayé par l'outbox, <b>sans renvoi aux autres
 * destinataires</b>, qui ont chacun leur notification et leur événement.
 */
class PanneSmtpIT extends NotificationsITBase {

    @Test
    void l_envoi_en_echec_est_reessaye_seul() throws Exception {
        Compte enPanne = gestionnaire("smtp.panne@cleanic.sn");
        Compte joignable = gestionnaire("smtp.ok@cleanic.sn");
        Compte createur = magasinier("smtp.createur@cleanic.sn");
        bon("bon-smtp", createur);
        doThrow(new MessagingException("SMTP indisponible"))
                .when(emailService).sendHtmlEmail(eq(enPanne.email()), anyString(), anyString());

        publierBon(TypesEvenement.PIECE_CREEE, "bon-smtp", createur, null);
        traiterTout();

        assertThat(mongoTemplate.findById("bon-smtp", com.example.Pointage_Cleanic.entities.stockv2.BonEntree.class))
                .as("bon créé").isNotNull();
        Notification enEchec = courriel(enPanne);
        assertThat(enEchec.getCanaux().get(CanalNotification.EMAIL).getStatut()).isEqualTo(StatutCanal.ECHEC);
        assertThat(enEchec.getCanaux().get(CanalNotification.EMAIL).getErreur()).contains("SMTP indisponible");
        assertThat(courriel(joignable).getCanaux().get(CanalNotification.EMAIL).getStatut()).isEqualTo(StatutCanal.ENVOYE);
        assertThat(enEchec.getCourriel().getSujet()).startsWith("Nouveau bon d'entrée");
        EvenementDomaine evt = evenementEmail(enEchec);
        assertThat(evt.getStatut()).isEqualTo(StatutEvenement.A_TRAITER);
        assertThat(evt.getTentatives()).isEqualTo(1);
        assertThat(evt.getProchainEssai()).isAfter(Instant.now());

        // Le SMTP revient ; l'heure du nouvel essai est atteinte.
        doNothing().when(emailService).sendHtmlEmail(eq(enPanne.email()), anyString(), anyString());
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(evt.getId())),
                new Update().set("prochainEssai", Instant.now().minusSeconds(1)), EvenementDomaine.class);
        traiterTout();

        assertThat(courriel(enPanne).getCanaux().get(CanalNotification.EMAIL).getStatut()).isEqualTo(StatutCanal.ENVOYE);
        assertThat(courriel(enPanne).getCanaux().get(CanalNotification.EMAIL).getTentatives()).isEqualTo(2);
        assertThat(mongoTemplate.findById(evt.getId(), EvenementDomaine.class).getStatut()).isEqualTo(StatutEvenement.TRAITE);
        verify(emailService, times(2)).sendHtmlEmail(eq(enPanne.email()), anyString(), anyString());
        // Aucun renvoi au destinataire joignable.
        verify(emailService, times(1)).sendHtmlEmail(eq(joignable.email()), anyString(), anyString());
        // Le mail de création ne va pas dans la cloche.
        assertThat(courriel(joignable).getCanaux()).containsOnlyKeys(CanalNotification.EMAIL);
    }

    private Notification courriel(Compte c) {
        return notificationsDe(c).stream().filter(n -> n.getType().equals(TypesNotification.BON_CREE))
                .findFirst().orElseThrow();
    }

    private EvenementDomaine evenementEmail(Notification n) {
        return mongoTemplate.findOne(Query.query(Criteria.where("type").is(TypesEvenement.NOTIFICATION_CREEE)
                .and("agregatId").is(n.getId()).and("payload.canal").is("EMAIL")), EvenementDomaine.class);
    }
}
