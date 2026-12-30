package com.example.Pointage_Cleanic.repositories.sms;

import com.example.Pointage_Cleanic.Enum.sms.StatutSms;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.Optional;

/** Journal des SMS envoyés (lot 1 / 1k). */
public interface SmsEnvoyeRepository extends MongoRepository<SmsEnvoye, String> {

    long countByCompteIdAndStatutAndLeAfter(String compteId, StatutSms statut, Instant depuis);

    long countByNumeroEmpreinteAndStatutAndLeAfter(String numeroEmpreinte, StatutSms statut, Instant depuis);

    Optional<SmsEnvoye> findFirstByCompteIdAndStatutOrderByLeDesc(String compteId, StatutSms statut);
}
