package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.Enum.notifications.StatutCanal;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.evenements.EvenementPublisher;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Notifications;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Écriture des notifications (lot 1 / 1k, D14). <b>Appelée seulement par un consommateur
 * d'événements transactionnel</b> (vérifié par {@code NotificationsParConsommateursArchTest}) : la
 * notification et ses événements de canal sont écrits avec la trace de consommation, tout ou rien.
 * <ul>
 *   <li>canaux du type lus à la date de l'événement (paramètre daté {@code notifications.canaux},
 *       défaut {@link TypesNotification#CANAUX_PAR_DEFAUT}) ; aucun canal = type coupé, rien n'est écrit ;</li>
 *   <li>une notification par compte destinataire actif (dédoublonné ; inconnu ou inactif ignoré) ;</li>
 *   <li>un événement {@code NOTIFICATION_CREEE} par notification et par canal.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ProductionNotifications {

    public static final String AGREGAT = "NOTIFICATION";
    public static final String CANAL = "canal";

    private final MongoTemplate mongoTemplate;
    private final CompteRepository compteRepository;
    private final EvenementPublisher publisher;
    private final ParametreService parametres;
    private final Clock clock;

    /** Ce qu'il faut notifier. {@code courriel} : corps propre du canal EMAIL, sinon titre et message. */
    public record Demande(String type, Collection<String> destinataires, String titre, String message,
                          String lien, Notification.Objet objet, Notification.Courriel courriel) {
    }

    public List<Notification> notifier(EvenementDomaine source, Demande d) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Notification hors transaction : elle s'écrit dans le consommateur qui la produit");
        }
        List<CanalNotification> canaux = canaux(d.type(), source);
        if (canaux.isEmpty() || d.destinataires() == null) {
            return List.of();
        }
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        d.destinataires().stream().filter(Objects::nonNull).filter(s -> !s.isBlank()).forEach(ids::add);
        LocalDate aujourdhui = LocalDate.now(clock);
        List<Notification> creees = new ArrayList<>();
        for (Compte c : compteRepository.findAllById(ids)) {
            if (!ServiceDroits.estActif(c, aujourdhui)) {
                continue;
            }
            Map<CanalNotification, Notification.EtatCanal> etats = new EnumMap<>(CanalNotification.class);
            canaux.forEach(k -> etats.put(k, Notification.EtatCanal.builder().statut(StatutCanal.A_ENVOYER).build()));
            Notification n = mongoTemplate.insert(Notification.builder()
                    .destinataireCompteId(c.getId())
                    .type(d.type())
                    .titre(d.titre())
                    .message(d.message())
                    .lien(d.lien())
                    .objet(d.objet())
                    .canaux(etats)
                    .courriel(canaux.contains(CanalNotification.EMAIL) ? d.courriel() : null)
                    .lue(false)
                    .creeLe(clock.instant())
                    .evenementId(source == null ? null : source.getId())
                    .build());
            for (CanalNotification k : canaux) {
                publisher.publier(TypesEvenement.NOTIFICATION_CREEE, AGREGAT, n.getId(), null, Map.of(CANAL, k.name()));
            }
            creees.add(n);
        }
        return creees;
    }

    @SuppressWarnings("unchecked")
    List<CanalNotification> canaux(String type, EvenementDomaine source) {
        LocalDate date = source == null || source.getSurvenuLe() == null ? LocalDate.now(clock)
                : LocalDate.ofInstant(source.getSurvenuLe(), clock.getZone());
        Map<String, Object> m = parametres.objetA(Notifications.CANAUX, date, Map.class);
        Object liste = m == null ? null : m.get(type);
        if (liste == null) {
            liste = TypesNotification.CANAUX_PAR_DEFAUT.getOrDefault(type, List.of());
        }
        List<CanalNotification> l = new ArrayList<>();
        for (Object k : (List<Object>) liste) {
            CanalNotification canal = CanalNotification.valueOf(String.valueOf(k));
            if (!l.contains(canal)) {
                l.add(canal);
            }
        }
        return l;
    }
}
