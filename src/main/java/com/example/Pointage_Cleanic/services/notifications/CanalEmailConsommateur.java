package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.services.EmailService;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.parametres.IdentiteEntreprise;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Canal EMAIL (lot 1 / 1k, D14) : un envoi à l'adresse de connexion du compte destinataire.
 * <b>Un échec SMTP lève l'erreur</b> : l'outbox réessaie ce seul envoi (1 min → 1 h, puis
 * {@code EN_ERREUR}), sans renvoi aux autres destinataires, qui ont chacun leur notification.
 */
@Component
@RequiredArgsConstructor
public class CanalEmailConsommateur implements ConsommateurEvenement {

    public static final String NOM = "notifications-canal-email";

    private final EtatCanaux etats;
    private final CompteRepository compteRepository;
    private final EmailService emailService;
    private final IdentiteEntreprise identite;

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
        etats.pour(evt, CanalNotification.EMAIL).ifPresent(this::envoyer);
    }

    private void envoyer(Notification n) {
        String email = compteRepository.findById(n.getDestinataireCompteId()).map(Compte::email).orElse(null);
        if (email == null || email.isBlank()) {
            etats.marquer(n, CanalNotification.EMAIL, StatutCanal.SANS_ADRESSE, null);
            return;
        }
        Notification.Courriel c = n.getCourriel() != null ? n.getCourriel()
                : new Notification.Courriel(n.getTitre(), corpsParDefaut(n));
        try {
            emailService.sendHtmlEmail(email, c.getSujet(), c.getCorpsHtml());
        } catch (Exception e) {
            etats.marquer(n, CanalNotification.EMAIL, StatutCanal.ECHEC, e.getClass().getSimpleName() + " : " + e.getMessage());
            throw new IllegalStateException("Envoi de l'e-mail de la notification " + n.getId() + " échoué", e);
        }
        etats.marquer(n, CanalNotification.EMAIL, StatutCanal.ENVOYE, null);
    }

    private String corpsParDefaut(Notification n) {
        return "<html><body style=\"font-family:Arial, sans-serif;\"><h3>" + echapper(n.getTitre()) + "</h3><p>"
                + echapper(n.getMessage()) + "</p>" + identite.finMailHtml() + "</body></html>";
    }

    private static String echapper(String v) {
        return v == null ? "" : v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
