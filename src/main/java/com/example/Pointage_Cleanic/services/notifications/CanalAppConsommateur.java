package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Dto.notifications.NotificationDto;
import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Canal APP (lot 1 / 1k, D14) : poussée STOMP sur {@code /user/queue/notifications} du compte
 * destinataire (le principal STOMP est l'identifiant du compte, {@code JwtChannelInterceptor}).
 * Un compte non connecté ne reçoit rien en direct : la cloche relit {@code /api/moi/notifications}.
 */
@Component
@RequiredArgsConstructor
public class CanalAppConsommateur implements ConsommateurEvenement {

    public static final String NOM = "notifications-canal-app";
    public static final String FILE = "/queue/notifications";

    private final EtatCanaux etats;
    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public String nom() {
        return NOM;
    }

    @Override
    public Set<String> types() {
        return Set.of(TypesEvenement.NOTIFICATION_CREEE);
    }

    @Override
    public boolean effetsExternes() {
        return true;
    }

    @Override
    public void traiter(EvenementDomaine evt) {
        etats.pour(evt, CanalNotification.APP).ifPresent(n -> {
            messagingTemplate.convertAndSendToUser(n.getDestinataireCompteId(), FILE, NotificationDto.de(n));
            etats.marquer(n, CanalNotification.APP, StatutCanal.ENVOYE, null);
        });
    }
}
