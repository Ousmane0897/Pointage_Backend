package com.example.Pointage_Cleanic.services.sms;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Faux fournisseur SMS (lot 1 / 1k, D11) : n'envoie rien, garde les {@value #CAPACITE} derniers
 * messages <b>en mémoire seulement</b> (jamais en base : un message peut porter un code à usage
 * unique ; décision du 28/12). Vidé à chaque redémarrage. Lisible hors prod par
 * {@code GET /api/developpement/sms} (écran de développement, e2e).
 *
 * <p>Actif quand {@code sms.fournisseur=factice} (défaut hors prod). Refusé en prod au démarrage
 * par {@code SecretsRequisVerificateur}.
 */
@Component
@ConditionalOnProperty(name = "sms.fournisseur", havingValue = FournisseurSmsFactice.NOM, matchIfMissing = true)
public class FournisseurSmsFactice implements FournisseurSms {

    public static final String NOM = "factice";
    static final int CAPACITE = 200;

    private final Deque<SmsFactice> messages = new ConcurrentLinkedDeque<>();
    private final Clock clock;

    public FournisseurSmsFactice(Clock clock) {
        this.clock = clock;
    }

    /** Message « envoyé » par le faux fournisseur, du plus récent au plus ancien dans les listes. */
    public record SmsFactice(String id, Instant le, String numero, String message, String reference) {
    }

    @Override
    public String nom() {
        return NOM;
    }

    @Override
    public boolean disponible() {
        return true;
    }

    @Override
    public ResultatEnvoi envoyer(String numeroE164, String message, String reference) {
        String id = "FACTICE-" + UUID.randomUUID();
        messages.addFirst(new SmsFactice(id, clock.instant(), numeroE164, message, reference));
        while (messages.size() > CAPACITE) {
            messages.pollLast();
        }
        return ResultatEnvoi.reussi(id);
    }

    /** Derniers messages, du plus récent au plus ancien. */
    public List<SmsFactice> messages() {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }

    /** Dernier message reçu par ce numéro. */
    public Optional<SmsFactice> dernierPour(String numeroE164) {
        return messages.stream().filter(m -> m.numero().equals(numeroE164)).findFirst();
    }

    public void vider() {
        messages.clear();
    }
}
