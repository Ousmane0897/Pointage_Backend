package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Dto.notifications.NotificationDto;
import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Cloche du compte connecté (lot 1 / 1k, D14) : ses notifications du canal APP seulement (une
 * notification purement e-mail, comme le mail de création d'un bon, n'y figure pas). Une
 * notification d'un autre compte répond 404, comme une notification inconnue.
 */
@Service
@RequiredArgsConstructor
public class MesNotificationsService {

    public static final int TAILLE_MAX = 100;

    private final MongoTemplate mongoTemplate;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public PageResponse<NotificationDto> lister(boolean nonLues, int page, int size) {
        int taille = Math.max(1, Math.min(size, TAILLE_MAX));
        Criteria c = mesNotifications();
        if (nonLues) {
            c = c.and("lue").is(false);
        }
        long total = mongoTemplate.count(new Query(c), Notification.class);
        Query q = new Query(c).with(Sort.by(Sort.Direction.DESC, "creeLe"))
                .skip((long) Math.max(page, 0) * taille).limit(taille);
        return PageResponse.of(mongoTemplate.find(q, Notification.class).stream().map(NotificationDto::de).toList(), total);
    }

    public long nombreNonLues() {
        return mongoTemplate.count(new Query(mesNotifications().and("lue").is(false)), Notification.class);
    }

    /** Idempotent : une notification déjà lue garde sa date de lecture. */
    public NotificationDto marquerLue(String id) {
        Query q = new Query(mesNotifications().and("_id").is(id));
        Notification n = mongoTemplate.findOne(q, Notification.class);
        if (n == null) {
            throw new ResourceNotFoundException("Notification introuvable : " + id);
        }
        if (!n.isLue()) {
            mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(id).and("lue").is(false)),
                    new Update().set("lue", true).set("lueLe", clock.instant()), Notification.class);
            n = mongoTemplate.findById(id, Notification.class);
        }
        return NotificationDto.de(n);
    }

    /** Marque lues toutes les notifications du compte ; renvoie le nombre marqué. */
    public long toutLu() {
        return mongoTemplate.updateMulti(new Query(mesNotifications().and("lue").is(false)),
                new Update().set("lue", true).set("lueLe", clock.instant()), Notification.class).getModifiedCount();
    }

    private Criteria mesNotifications() {
        String compteId = currentUserProvider.currentUserId();
        if (compteId == null) {
            throw new AccessDeniedException("Compte inconnu");
        }
        return Criteria.where("destinataireCompteId").is(compteId)
                .and("canaux." + CanalNotification.APP.name()).exists(true);
    }
}
