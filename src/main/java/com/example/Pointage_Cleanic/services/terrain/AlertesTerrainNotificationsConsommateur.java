package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.notifications.ProductionNotifications;
import com.example.Pointage_Cleanic.services.notifications.ProductionNotifications.Demande;
import com.example.Pointage_Cleanic.services.notifications.TypesNotification;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Notification persistée du compte destinataire d'une alerte Terrain (lot 1 / 1k, D14), consommateur
 * transactionnel. Les destinataires {@code terrain.escalade.destinataires} sont des identifiants de
 * compte : avant 1k, le ciblage STOMP par e-mail ne les atteignait jamais (« Écrans cassés en production »).
 */
@Component
@RequiredArgsConstructor
public class AlertesTerrainNotificationsConsommateur implements ConsommateurEvenement {

    public static final String NOM = "alertes-terrain-notifications";
    public static final String LIEN = "/admin/exploitation-v2/terrain/alertes";

    private final ProductionNotifications production;

    @Override
    public String nom() {
        return NOM;
    }

    @Override
    public Set<String> types() {
        return AlertesTerrainDiffusionConsommateur.TYPES;
    }

    @Override
    public void traiter(EvenementDomaine evt) {
        Object destinataire = evt.getPayload().get(AlerteService.DESTINATAIRE);
        if (destinataire == null) {
            return;
        }
        String type = switch (evt.getType()) {
            case TypesEvenement.ALERTE_TERRAIN_OUVERTE -> TypesNotification.ALERTE_TERRAIN_OUVERTE;
            case TypesEvenement.ALERTE_TERRAIN_ESCALADEE -> TypesNotification.ALERTE_TERRAIN_ESCALADEE;
            default -> TypesNotification.ALERTE_TERRAIN_RESOLUE;
        };
        production.notifier(evt, new Demande(type, List.of(destinataire.toString()),
                (String) evt.getPayload().get(AlerteService.TITRE), (String) evt.getPayload().get(AlerteService.MESSAGE),
                LIEN, new Notification.Objet(AlerteService.AGREGAT, evt.getAgregatId()), null));
    }
}
