package com.example.Pointage_Cleanic.services.sms;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Message clair au démarrage quand aucun fournisseur SMS n'est disponible (lot 1 / 1k, décision du
 * 28/12) : l'application démarre, mais la double authentification et les SMS restent désactivés.
 * L'annexe 1k de {@code basculement-v3.md} demande au prestataire de relever cette ligne.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EtatSms {

    public static final String MESSAGE_INDISPONIBLE =
            "Fournisseur SMS : aucun. La double authentification et les envois de SMS sont désactivés "
                    + "tant qu'un fournisseur réel n'est pas configuré (variable SMS_FOURNISSEUR).";

    private final FournisseurSms fournisseur;

    @EventListener(ApplicationReadyEvent.class)
    public void signalerAuDemarrage() {
        if (fournisseur.disponible()) {
            log.info("Fournisseur SMS : {}", fournisseur.nom());
        } else {
            log.warn(MESSAGE_INDISPONIBLE);
        }
    }
}
