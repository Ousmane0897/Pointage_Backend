package com.example.Pointage_Cleanic.notifications;

import com.example.Pointage_Cleanic.config.OutboxDeTest;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.evenements.EvenementConsomme;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.EmailService;
import com.example.Pointage_Cleanic.services.evenements.DispatcherEvenements;
import com.example.Pointage_Cleanic.services.evenements.EvenementPublisher;
import com.example.Pointage_Cleanic.services.pieces.TraceurPieces;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.Mockito.reset;

/**
 * Contexte commun des tests des notifications (lot 1 / 1k, D14) : envoi d'e-mail simulé (panne
 * SMTP commandée par le test) et espion sur STOMP (destinataire de chaque poussée). Un seul contexte
 * Spring pour {@code NotificationsIT} et {@code PanneSmtpIT}.
 */
abstract class NotificationsITBase extends SecuriteITBase {

    @MockBean EmailService emailService;
    @SpyBean SimpMessagingTemplate messagingTemplate;

    @Autowired DispatcherEvenements dispatcher;
    @Autowired EvenementPublisher publisher;
    @Autowired ExecuteurTransactionnel executeur;

    @BeforeEach
    void viderNotifications() {
        mongoTemplate.remove(new Query(), Notification.class);
        mongoTemplate.remove(new Query(), EvenementDomaine.class);
        mongoTemplate.remove(new Query(), EvenementConsomme.class);
        reset(emailService, messagingTemplate);
    }

    @AfterEach
    void sansAuteur() {
        SecurityContextHolder.clearContext();
    }

    /** Gestionnaire du workflow des bons (VALIDATION sur stock.workflowValidation). */
    Compte gestionnaire(String email) {
        return compte(email, profilDeTest(Map.of("stock.workflowValidation", NiveauDroit.VALIDATION), Set.of()));
    }

    Compte magasinier(String email) {
        return compte(email, profilDeTest(Map.of("stock.bonsEntree", NiveauDroit.SAISIE), Set.of()));
    }

    BonEntree bon(String id, Compte createur) {
        return mongoTemplate.save(BonEntree.builder().id(id).reference("BE-T-" + id)
                .creeParId(createur == null ? null : createur.getId()).build());
    }

    /** Publie un événement de pièce de bon d'entrée, comme le fait {@code TraceurPieces}, au nom de {@code auteur}. */
    void publierBon(String type, String bonId, Compte auteur, String motif) {
        SecurityContextHolder.getContext().setAuthentication(auteur == null ? null
                : new UsernamePasswordAuthenticationToken(auteur.email(), null, List.of()));
        Map<String, Object> payload = new HashMap<>();
        // Charge utile de TraceurPieces (le registre des pièces la lit aussi).
        payload.put(TraceurPieces.TYPE_PIECE, "BE");
        payload.put(TraceurPieces.NUMERO, null);
        payload.put(TraceurPieces.LIBELLE_NUMERO, "BE-2026-0099");
        payload.put(TraceurPieces.STATUT_PIECE, "BROUILLON");
        payload.put(TraceurPieces.STATUT_METIER, "BROUILLON");
        payload.put(TraceurPieces.MONTANT, 0L);
        payload.put(TraceurPieces.CREE_LE, java.time.LocalDateTime.now().toString());
        payload.put(TraceurPieces.MOTIF, motif);
        executeur.executer(() -> publisher.publier(type, "BE", bonId, null, payload));
        SecurityContextHolder.clearContext();
    }

    /** Dispatcher jusqu'à épuisement (borné) : les notifications publient leurs propres événements. */
    void traiterTout() {
        OutboxDeTest.traiterJusquaEpuisement(dispatcher);
    }

    List<Notification> notificationsDe(Compte c) {
        return mongoTemplate.find(Query.query(Criteria.where("destinataireCompteId").is(c.getId())), Notification.class);
    }
}
