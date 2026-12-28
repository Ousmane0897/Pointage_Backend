package com.example.Pointage_Cleanic.services.sms;

import com.example.Pointage_Cleanic.Enum.sms.StatutSms;
import com.example.Pointage_Cleanic.Enum.sms.UsageSms;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import com.example.Pointage_Cleanic.repositories.sms.SmsEnvoyeRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Envoi des SMS (lot 1 / 1k) : appelle le {@link FournisseurSms} actif et inscrit chaque envoi dans
 * {@code sms_envoyes}, <b>sans le texte</b> et sans le numéro en clair (écart 2 accepté le 28/12).
 *
 * <p>Jamais dans une transaction (appel externe) : le second facteur l'appelle pendant la requête de
 * connexion, hors transaction ; le canal SMS des notifications depuis un consommateur à effets externes.
 * Le texte d'un message n'est jamais journalisé.
 */
@Slf4j
@Service
public class ServiceSms {

    /** Durée de conservation du journal des envois (durée technique de D15). */
    static final Duration CONSERVATION = Duration.ofDays(30);

    private final FournisseurSms fournisseur;
    private final SmsEnvoyeRepository repository;
    private final Clock clock;
    private final byte[] cleEmpreinte;

    public ServiceSms(FournisseurSms fournisseur, SmsEnvoyeRepository repository, Clock clock,
                      @Value("${jwt.secret}") String secret) {
        this.fournisseur = fournisseur;
        this.repository = repository;
        this.clock = clock;
        // Sous-clé dédiée : l'empreinte d'un numéro ne se recalcule pas sans le secret du serveur.
        this.cleEmpreinte = hmac(secret.getBytes(StandardCharsets.UTF_8), "sms_envoyes.numero");
    }

    public boolean disponible() {
        return fournisseur.disponible();
    }

    public String nomFournisseur() {
        return fournisseur.nom();
    }

    /**
     * Envoie un SMS et l'inscrit au journal des envois.
     *
     * @return l'entrée du journal (statut {@code ENVOYE}, {@code ECHEC} ou {@code NON_DISPONIBLE})
     */
    public SmsEnvoye envoyer(String compteId, String numeroE164, String message, UsageSms usage, String reference) {
        Instant maintenant = clock.instant();
        SmsEnvoye.SmsEnvoyeBuilder entree = SmsEnvoye.builder()
                .le(maintenant)
                .compteId(compteId)
                .usage(usage)
                .numeroMasque(masquer(numeroE164))
                .numeroEmpreinte(empreinte(numeroE164))
                .fournisseur(fournisseur.nom())
                .reference(reference)
                .expireLe(Date.from(maintenant.plus(CONSERVATION)));
        if (!fournisseur.disponible()) {
            entree.statut(StatutSms.NON_DISPONIBLE).erreur("Aucun fournisseur SMS configuré");
        } else {
            ResultatEnvoi r;
            try {
                r = fournisseur.envoyer(numeroE164, message, reference);
            } catch (RuntimeException e) {
                r = ResultatEnvoi.echec(e.getClass().getSimpleName());
            }
            entree.statut(r.envoye() ? StatutSms.ENVOYE : StatutSms.ECHEC)
                    .referenceFournisseur(r.referenceFournisseur())
                    .erreur(r.erreur());
            if (!r.envoye()) {
                log.warn("SMS {} non envoyé à {} par {} : {}", usage, masquer(numeroE164), fournisseur.nom(), r.erreur());
            }
        }
        return repository.save(entree.build());
    }

    /** SMS envoyés à ce compte depuis cet instant. */
    public long envoisCompteDepuis(String compteId, Instant depuis) {
        return repository.countByCompteIdAndStatutAndLeAfter(compteId, StatutSms.ENVOYE, depuis);
    }

    /** SMS envoyés à ce numéro depuis cet instant. */
    public long envoisNumeroDepuis(String numeroE164, Instant depuis) {
        return repository.countByNumeroEmpreinteAndStatutAndLeAfter(empreinte(numeroE164), StatutSms.ENVOYE, depuis);
    }

    /** Dernier SMS envoyé à ce compte. */
    public Optional<Instant> dernierEnvoi(String compteId) {
        return repository.findFirstByCompteIdAndStatutOrderByLeDesc(compteId, StatutSms.ENVOYE).map(SmsEnvoye::getLe);
    }

    /** Empreinte HMAC-SHA256 du numéro (comptage par numéro sans le stocker). */
    public String empreinte(String numeroE164) {
        if (numeroE164 == null) {
            return null;
        }
        return HexFormat.of().formatHex(hmac(cleEmpreinte, numeroE164));
    }

    /** {@code +221 •• ••• •• 34} : seuls les deux derniers chiffres restent. */
    public static String masquer(String numeroE164) {
        if (numeroE164 == null || numeroE164.length() < 4) {
            return null;
        }
        String fin = numeroE164.substring(numeroE164.length() - 2);
        return numeroE164.startsWith("+221") ? "+221 •• ••• •• " + fin : "•••• " + fin;
    }

    private static byte[] hmac(byte[] cle, String valeur) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cle, "HmacSHA256"));
            return mac.doFinal(valeur.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 indisponible", e);
        }
    }
}
