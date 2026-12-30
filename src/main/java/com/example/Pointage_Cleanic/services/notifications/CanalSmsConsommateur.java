package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.Enum.sms.StatutSms;
import com.example.Pointage_Cleanic.Enum.sms.UsageSms;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.services.comptes.DeuxiemeFacteur;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.sms.ServiceSms;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Canal SMS (lot 1 / 1k, D11, D14), au numéro du compte ({@code identifiants.telephone}). Activé
 * pour aucun type au départ (écart 5). Sans fournisseur ({@code aucun}) : {@code NON_DISPONIBLE},
 * sans nouvel essai ; sans numéro : {@code SANS_ADRESSE} ; échec du fournisseur : nouvel essai par
 * l'outbox.
 */
@Component
@RequiredArgsConstructor
public class CanalSmsConsommateur implements ConsommateurEvenement {

    public static final String NOM = "notifications-canal-sms";

    private final EtatCanaux etats;
    private final CompteRepository compteRepository;
    private final ServiceSms serviceSms;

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
        etats.pour(evt, CanalNotification.SMS).ifPresent(this::envoyer);
    }

    private void envoyer(Notification n) {
        if (!serviceSms.disponible()) {
            etats.marquer(n, CanalNotification.SMS, StatutCanal.NON_DISPONIBLE, "aucun fournisseur SMS");
            return;
        }
        String numero = compteRepository.findById(n.getDestinataireCompteId()).map(DeuxiemeFacteur::numeroDe).orElse(null);
        if (numero == null) {
            etats.marquer(n, CanalNotification.SMS, StatutCanal.SANS_ADRESSE, null);
            return;
        }
        String texte = n.getTitre() + (n.getMessage() == null ? "" : " : " + n.getMessage());
        SmsEnvoye envoi = serviceSms.envoyer(n.getDestinataireCompteId(), numero, texte, UsageSms.NOTIFICATION, n.getId());
        if (envoi.getStatut() == StatutSms.NON_DISPONIBLE) {
            etats.marquer(n, CanalNotification.SMS, StatutCanal.NON_DISPONIBLE, "aucun fournisseur SMS");
            return;
        }
        if (envoi.getStatut() != StatutSms.ENVOYE) {
            etats.marquer(n, CanalNotification.SMS, StatutCanal.ECHEC, envoi.getErreur());
            throw new IllegalStateException("Envoi du SMS de la notification " + n.getId() + " échoué");
        }
        etats.marquer(n, CanalNotification.SMS, StatutCanal.ENVOYE, null);
    }
}
