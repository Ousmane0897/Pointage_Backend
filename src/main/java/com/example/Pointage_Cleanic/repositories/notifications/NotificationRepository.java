package com.example.Pointage_Cleanic.repositories.notifications;

import com.example.Pointage_Cleanic.entities.notifications.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

/** Notifications (lot 1 / 1k, D14) ; index {@code destinataire_lue_creeLe}. */
public interface NotificationRepository extends MongoRepository<Notification, String> {

    Page<Notification> findByDestinataireCompteId(String compteId, Pageable page);

    Page<Notification> findByDestinataireCompteIdAndLueFalse(String compteId, Pageable page);

    long countByDestinataireCompteIdAndLueFalse(String compteId);

    Optional<Notification> findByIdAndDestinataireCompteId(String id, String compteId);
}
