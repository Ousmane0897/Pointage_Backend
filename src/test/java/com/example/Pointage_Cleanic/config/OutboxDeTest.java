package com.example.Pointage_Cleanic.config;

import com.example.Pointage_Cleanic.services.evenements.DispatcherEvenements;

/**
 * Traitement de l'outbox dans les tests, le dispatcher planifié étant coupé.
 *
 * <p>Un lot du dispatcher compte au plus 50 événements, et depuis 1k (D14) les consommateurs en
 * publient d'autres pendant le lot (un événement {@code NOTIFICATION_CREEE} par destinataire et par
 * canal). <b>La base de test est partagée</b> : le nombre de comptes destinataires, donc d'événements,
 * dépend des tests passés avant. Un test qui vérifie l'effet d'un consommateur ou « aucun événement
 * restant » traite donc l'outbox <b>jusqu'à épuisement</b>, jamais en un seul lot.
 *
 * <p>Un événement en échec (canal e-mail sans SMTP en test) est remis à plus tard et ne revient pas
 * dans la boucle : celle-ci s'arrête dès qu'un lot ne traite plus rien.
 */
public final class OutboxDeTest {

    /** Nombre maximal de lots : au-delà, l'outbox ne se vide pas, ce qui est un défaut. */
    public static final int PASSAGES_MAX = 20;

    private OutboxDeTest() {
    }

    /** @return le nombre de lots qui ont traité au moins un événement */
    public static int traiterJusquaEpuisement(DispatcherEvenements dispatcher) {
        for (int passe = 0; passe < PASSAGES_MAX; passe++) {
            if (dispatcher.traiterLot() == 0) {
                return passe;
            }
        }
        throw new AssertionError("outbox non épuisée après " + PASSAGES_MAX + " lots");
    }
}
