package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.Enum.comptes.UsageCode;
import com.example.Pointage_Cleanic.Enum.sms.StatutSms;
import com.example.Pointage_Cleanic.Enum.sms.UsageSms;
import com.example.Pointage_Cleanic.entities.comptes.CodeUsageUnique;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import com.example.Pointage_Cleanic.repositories.comptes.CodeUsageUniqueRepository;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Securite;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.sms.ServiceSms;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Codes du second facteur envoyés par SMS (lot 1 / 1k, D9 ; règles du plan validé le 28/12, §4).
 *
 * <ul>
 *   <li>code de 6 chiffres tiré par {@link SecureRandom}, seul son <b>BCrypt</b> est stocké
 *       ({@code codes_usage_unique}) ; comparaison par {@link PasswordEncoder#matches}, à temps constant ;</li>
 *   <li>jeton d'étape ({@code defi}) opaque de 256 bits remis au navigateur, stocké en sha256 ;</li>
 *   <li>validité, essais, délai de renvoi et limites d'envoi : paramètres datés
 *       {@code securite.deuxiemeFacteur.*}, lus à la date du jour ;</li>
 *   <li>un code faux compte comme un échec de connexion de l'identifiant saisi
 *       ({@link VerrouillageConnexion}) : au seuil (3), l'identifiant est verrouillé et le code invalidé ;</li>
 *   <li>le SMS part <b>pendant la requête, hors transaction et hors outbox</b> (écart 1 du 28/12) :
 *       le code en clair n'est écrit dans aucune collection ni aucun journal.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class DeuxiemeFacteur {

    static final int LONGUEUR_CODE = 6;
    /** Le jeton d'étape survit au code, pour permettre le renvoi pendant une connexion. */
    static final Duration DUREE_DEFI = Duration.ofMinutes(15);
    private static final SecureRandom ALEA = new SecureRandom();

    private final CodeUsageUniqueRepository repository;
    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final ServiceSms serviceSms;
    private final ParametreService parametres;
    private final VerrouillageConnexion verrouillage;
    private final JournalAcces journal;
    private final Clock clock;

    /**
     * Étape remise au navigateur après un mot de passe juste. Le code n'y figure jamais.
     * {@code delaiRenvoiSecondes} : délai daté à respecter avant de demander un nouveau code (le
     * compte à rebours de l'écran s'y règle ; le serveur reste juge, 429 {@code ENVOIS_LIMITES}).
     */
    public record Defi(String defi, String telephoneMasque, long expireDansSecondes, long delaiRenvoiSecondes) {
    }

    /** Refus d'une étape, avec le statut et le code d'erreur à renvoyer. */
    @Getter
    public static class Refus extends RuntimeException {
        private final HttpStatus statut;
        private final String code;

        public Refus(HttpStatus statut, String code, String message) {
            super(message);
            this.statut = statut;
            this.code = code;
        }
    }

    // ------------------------------------------------------------------
    // Connexion
    // ------------------------------------------------------------------

    /** Après un mot de passe juste : envoie un code au numéro du compte et ouvre l'étape. */
    public Defi demarrer(Compte compte, String identifiant) {
        String numero = numeroDe(compte);
        if (numero == null) {
            journal.connexion(TypeEvenementAcces.TELEPHONE_REQUIS, identifiant, compte.getId(), "aucun numéro");
            throw new Refus(HttpStatus.FORBIDDEN, "TELEPHONE_REQUIS",
                    "La double authentification est exigée pour votre compte, mais aucun numéro n'y est enregistré. "
                            + "Adressez-vous à la Direction.");
        }
        invaliderEnCours(compte.getId(), UsageCode.DEUXIEME_FACTEUR);
        String defi = jeton();
        CodeUsageUnique c = CodeUsageUnique.builder()
                .compteId(compte.getId())
                .usage(UsageCode.DEUXIEME_FACTEUR)
                .identifiant(identifiant)
                .defiHash(sha256(defi))
                .creeLe(clock.instant())
                .expireLe(Date.from(clock.instant().plus(DUREE_DEFI)))
                .build();
        envoyerCode(c, compte.getId(), numero, identifiant, UsageSms.DEUXIEME_FACTEUR, true);
        return new Defi(defi, ServiceSms.masquer(numero), validite().toSeconds(), delaiRenvoi());
    }

    /** Nouveau code pour une étape en cours ; le code précédent ne vaut plus. */
    public Defi renvoyer(String defi, Compte compte) {
        CodeUsageUnique c = etape(defi, UsageCode.DEUXIEME_FACTEUR);
        String numero = numeroDe(compte);
        if (numero == null) {
            throw new Refus(HttpStatus.FORBIDDEN, "TELEPHONE_REQUIS", "Aucun numéro enregistré pour ce compte.");
        }
        envoyerCode(c, compte.getId(), numero, c.getIdentifiant(), UsageSms.DEUXIEME_FACTEUR, false);
        return new Defi(defi, ServiceSms.masquer(numero), validite().toSeconds(), delaiRenvoi());
    }

    /** Compte concerné par une étape (sans la consommer). */
    public String compteDe(String defi) {
        return etape(defi, UsageCode.DEUXIEME_FACTEUR).getCompteId();
    }

    /**
     * Vérifie le code d'une étape. Réussite : l'étape est consommée (un défi ne sert qu'une fois) et
     * l'identifiant du compte renvoyé.
     */
    public String verifier(String defi, String code) {
        CodeUsageUnique c = etape(defi, UsageCode.DEUXIEME_FACTEUR);
        verifierCode(c, code, c.getIdentifiant());
        journal.connexion(TypeEvenementAcces.DEUXIEME_FACTEUR_REUSSI, c.getIdentifiant(), c.getCompteId(), null);
        return c.getCompteId();
    }

    // ------------------------------------------------------------------
    // Vérification d'un nouveau numéro (le titulaire change son numéro)
    // ------------------------------------------------------------------

    /** Envoie un code au nouveau numéro ; renvoie le jeton d'étape. */
    public Defi demarrerVerification(Compte compte, String nouveauNumero) {
        invaliderEnCours(compte.getId(), UsageCode.VERIFICATION_TELEPHONE);
        String defi = jeton();
        CodeUsageUnique c = CodeUsageUnique.builder()
                .compteId(compte.getId())
                .usage(UsageCode.VERIFICATION_TELEPHONE)
                .identifiant(compte.email())
                .telephoneCible(nouveauNumero)
                .defiHash(sha256(defi))
                .creeLe(clock.instant())
                .expireLe(Date.from(clock.instant().plus(DUREE_DEFI)))
                .build();
        envoyerCode(c, compte.getId(), nouveauNumero, compte.email(), UsageSms.VERIFICATION_TELEPHONE, true);
        return new Defi(defi, ServiceSms.masquer(nouveauNumero), validite().toSeconds(), delaiRenvoi());
    }

    /** Vérifie le code reçu au nouveau numéro ; renvoie le numéro vérifié. */
    public String verifierNumero(String defi, String code, String compteId) {
        CodeUsageUnique c = etape(defi, UsageCode.VERIFICATION_TELEPHONE);
        if (!c.getCompteId().equals(compteId)) {
            throw new Refus(HttpStatus.UNAUTHORIZED, "DEFI_INVALIDE", "Étape inconnue ou terminée.");
        }
        verifierCode(c, code, c.getIdentifiant());
        return c.getTelephoneCible();
    }

    // ------------------------------------------------------------------

    /** Numéro du second facteur : celui du compte (décision du 28/12), jamais repris de la fiche. */
    public static String numeroDe(Compte compte) {
        String t = compte.getIdentifiants() == null ? null : compte.getIdentifiants().getTelephone();
        return t == null || t.isBlank() ? null : t;
    }

    private void envoyerCode(CodeUsageUnique c, String compteId, String numero, String identifiant,
                             UsageSms usage, boolean premierEnvoi) {
        LocalDate aujourdhui = LocalDate.now(clock);
        Instant maintenant = clock.instant();
        if (!serviceSms.disponible()) {
            throw new Refus(HttpStatus.SERVICE_UNAVAILABLE, "SMS_INDISPONIBLE", "L'envoi de SMS est indisponible.");
        }
        Duration delai = Duration.ofSeconds(parametres.entierA(Securite.CODE_DELAI_RENVOI_SECONDES, aujourdhui));
        long parCompte = parametres.entierA(Securite.CODE_ENVOIS_PAR_COMPTE_HEURE, aujourdhui);
        long parNumero = parametres.entierA(Securite.CODE_ENVOIS_PAR_NUMERO_JOUR, aujourdhui);
        Optional<Instant> dernier = serviceSms.dernierEnvoi(compteId);
        boolean tropTot = !premierEnvoi && dernier.isPresent() && dernier.get().plus(delai).isAfter(maintenant);
        if (tropTot
                || serviceSms.envoisCompteDepuis(compteId, maintenant.minus(Duration.ofHours(1))) >= parCompte
                || serviceSms.envoisNumeroDepuis(numero, maintenant.minus(Duration.ofHours(24))) >= parNumero) {
            journal.connexion(TypeEvenementAcces.DEUXIEME_FACTEUR_LIMITE, identifiant, compteId,
                    tropTot ? "renvoi trop rapproché" : "limite d'envois atteinte");
            throw new Refus(HttpStatus.TOO_MANY_REQUESTS, "ENVOIS_LIMITES",
                    tropTot ? "Patientez avant de demander un nouveau code."
                            : "Trop de codes envoyés. Réessayez plus tard.");
        }
        String code = code();
        Duration validite = validite();
        c.setHash(passwordEncoder.encode(code));
        c.setEssais(0);
        c.setInvalide(false);
        c.setValableJusqua(maintenant.plus(validite));
        c = repository.save(c);

        String message = "PointIC : votre code est " + code + ". Valable " + validite.toMinutes()
                + " min. Ne le communiquez a personne.";
        SmsEnvoye envoi = serviceSms.envoyer(compteId, numero, message, usage, c.getId());
        if (envoi.getStatut() != StatutSms.ENVOYE) {
            invalider(c);
            throw new Refus(HttpStatus.SERVICE_UNAVAILABLE, "SMS_INDISPONIBLE",
                    "Le code n'a pas pu être envoyé. Réessayez dans un instant.");
        }
        journal.connexion(TypeEvenementAcces.DEUXIEME_FACTEUR_ENVOYE, identifiant, compteId, envoi.getNumeroMasque());
    }

    private void verifierCode(CodeUsageUnique c, String code, String identifiant) {
        if (verrouillage.verrouilleJusqua(identifiant).isPresent()) {
            throw new Refus(HttpStatus.LOCKED, "COMPTE_VERROUILLE",
                    "Trop d'essais : connexion bloquée temporairement. Réessayez plus tard.");
        }
        if (c.getHash() == null || c.getValableJusqua() == null || !c.getValableJusqua().isAfter(clock.instant())) {
            invalider(c);
            journal.connexion(TypeEvenementAcces.DEUXIEME_FACTEUR_EXPIRE, identifiant, c.getCompteId(), null);
            throw new Refus(HttpStatus.UNAUTHORIZED, "CODE_EXPIRE", "Ce code a expiré. Reconnectez-vous.");
        }
        long essaisMax = parametres.entierA(Securite.CODE_ESSAIS, LocalDate.now(clock));
        // Essai compté avant la comparaison, atomiquement : deux saisies simultanées ne valent pas un seul essai.
        CodeUsageUnique etat = mongoTemplate.findAndModify(
                new Query(Criteria.where("_id").is(c.getId()).and("invalide").is(false)),
                new Update().inc("essais", 1),
                FindAndModifyOptions.options().returnNew(true),
                CodeUsageUnique.class);
        if (etat == null) {
            throw new Refus(HttpStatus.UNAUTHORIZED, "DEFI_INVALIDE", "Étape inconnue ou terminée. Reconnectez-vous.");
        }
        boolean juste = code != null && code.matches("\\d{" + LONGUEUR_CODE + "}")
                && passwordEncoder.matches(code, etat.getHash());
        if (juste && etat.getEssais() <= essaisMax) {
            invalider(etat);
            verrouillage.reinitialiser(identifiant);
            return;
        }
        boolean verrouille = verrouillage.enregistrerEchec(identifiant);
        if (verrouille || etat.getEssais() >= essaisMax) {
            invalider(etat);
        }
        journal.connexion(TypeEvenementAcces.DEUXIEME_FACTEUR_ECHOUE, identifiant, etat.getCompteId(), verrouille ? "seuil d'échecs atteint" : "code invalide");
        if (verrouille) {
            journal.connexion(TypeEvenementAcces.VERROUILLAGE, identifiant, etat.getCompteId(), "codes invalides");
            throw new Refus(HttpStatus.LOCKED, "COMPTE_VERROUILLE",
                    "Trop d'essais : connexion bloquée temporairement. Réessayez plus tard.");
        }
        if (etat.getEssais() >= essaisMax) {
            throw new Refus(HttpStatus.UNAUTHORIZED, "CODE_EXPIRE", "Trop d'essais pour ce code. Reconnectez-vous.");
        }
        throw new Refus(HttpStatus.UNAUTHORIZED, "CODE_INVALIDE", "Code incorrect.");
    }

    private CodeUsageUnique etape(String defi, UsageCode usage) {
        if (defi == null || defi.isBlank()) {
            throw new Refus(HttpStatus.UNAUTHORIZED, "DEFI_INVALIDE", "Étape inconnue ou terminée. Reconnectez-vous.");
        }
        String empreinte = sha256(defi);
        return repository.findByDefiHash(empreinte)
                .filter(c -> c.getUsage() == usage && !c.isInvalide())
                .filter(c -> c.getExpireLe() != null && c.getExpireLe().toInstant().isAfter(clock.instant()))
                .filter(c -> MessageDigest.isEqual(c.getDefiHash().getBytes(StandardCharsets.US_ASCII),
                        empreinte.getBytes(StandardCharsets.US_ASCII)))
                .orElseThrow(() -> new Refus(HttpStatus.UNAUTHORIZED, "DEFI_INVALIDE",
                        "Étape inconnue ou terminée. Reconnectez-vous."));
    }

    /** Invalide toutes les étapes en cours d'un compte (numéro changé : un code parti à l'ancien ne sert plus). */
    public void invaliderEtapes(String compteId) {
        invaliderEnCours(compteId, UsageCode.DEUXIEME_FACTEUR);
        invaliderEnCours(compteId, UsageCode.VERIFICATION_TELEPHONE);
    }

    private void invaliderEnCours(String compteId, UsageCode usage) {
        repository.findByCompteIdAndUsageAndInvalideFalse(compteId, usage).forEach(this::invalider);
    }

    private void invalider(CodeUsageUnique c) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(c.getId())),
                new Update().set("invalide", true).unset("hash").set("expireLe", Date.from(clock.instant())),
                CodeUsageUnique.class);
    }

    private long delaiRenvoi() {
        return parametres.entierA(Securite.CODE_DELAI_RENVOI_SECONDES, LocalDate.now(clock));
    }

    private Duration validite() {
        return Duration.ofMinutes(parametres.entierA(Securite.CODE_VALIDITE_MINUTES, LocalDate.now(clock)));
    }

    private static String code() {
        return String.format("%0" + LONGUEUR_CODE + "d", ALEA.nextInt(1_000_000));
    }

    private static String jeton() {
        byte[] b = new byte[32];
        ALEA.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String sha256(String valeur) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(valeur.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
