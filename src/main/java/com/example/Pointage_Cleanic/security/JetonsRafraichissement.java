package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.JetonRafraichissement;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.JetonRafraichissementRepository;
import com.example.Pointage_Cleanic.services.comptes.JournalAcces;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Securite;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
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
import java.util.UUID;

/**
 * Jetons de rafraîchissement (lot 1 / 1g, F018), portés par le cookie HttpOnly {@code pointic_rt}.
 *
 * <ul>
 *   <li><b>émission</b> à la connexion : nouvelle famille, session de
 *       {@code securite.jeton.dureeSessionHeures} au plus ;</li>
 *   <li><b>rotation</b> à chaque rafraîchissement : le jeton présenté est marqué utilisé
 *       (mise à jour conditionnelle atomique : un seul gagnant) et remplacé ;</li>
 *   <li><b>période de grâce</b> (C3, {@code securite.jeton.graceRafraichissementSecondes}, 30 s) :
 *       un jeton déjà utilisé, présenté de nouveau dans ce délai (deux onglets qui rafraîchissent
 *       en même temps), renvoie <b>le même</b> successeur, conservé chiffré (AES-GCM, clé dérivée du
 *       secret JWT) ; au-delà, c'est une réutilisation : toute la famille est révoquée et
 *       l'événement va au journal des accès ;</li>
 *   <li><b>inactivité</b> : refus si la dernière activité de la famille date de plus de
 *       {@code securite.session.inactiviteMinutes} + la durée du jeton d'accès (marge qui ne coupe
 *       pas un utilisateur actif, dont le front rafraîchit au plus toutes les 15 min) ;</li>
 *   <li><b>révocation</b> à la déconnexion, à la désactivation du compte et à la sortie.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class JetonsRafraichissement {

    private static final SecureRandom ALEA = new SecureRandom();

    private final JetonRafraichissementRepository repository;
    private final CompteRepository compteRepository;
    private final MongoTemplate mongoTemplate;
    private final ParametreService parametres;
    private final JournalAcces journal;
    private final JwtUtil jwtUtil;
    private final Clock clock;

    /** Jeton en clair (pour le cookie) et compte associé. */
    public record Emis(String jeton, Compte compte, Duration dureeRestante) {
    }

    /** Refus de rafraîchissement (401). */
    public static class RafraichissementRefuse extends RuntimeException {
        public RafraichissementRefuse(String motif) {
            super(motif);
        }
    }

    public Emis emettre(Compte compte) {
        Instant maintenant = clock.instant();
        Instant fin = maintenant.plus(Duration.ofHours(entier(Securite.DUREE_SESSION_HEURES)));
        String clair = nouveauJeton();
        repository.insert(JetonRafraichissement.builder()
                .compteId(compte.getId())
                .famille(UUID.randomUUID().toString())
                .hash(empreinte(clair))
                .creeLe(maintenant)
                .debutSession(maintenant)
                .derniereActivite(maintenant)
                .expireLe(Date.from(fin))
                .build());
        return new Emis(clair, compte, Duration.between(maintenant, fin));
    }

    public Emis rafraichir(String clair) {
        if (clair == null || clair.isBlank()) {
            throw new RafraichissementRefuse("Jeton de rafraîchissement absent");
        }
        Instant maintenant = clock.instant();
        JetonRafraichissement jeton = repository.findByHash(empreinte(clair))
                .orElseThrow(() -> new RafraichissementRefuse("Jeton de rafraîchissement inconnu"));
        if (jeton.isRevoque()) {
            throw new RafraichissementRefuse("Session terminée");
        }
        if (jeton.getExpireLe() == null || !maintenant.isBefore(jeton.getExpireLe().toInstant())) {
            throw new RafraichissementRefuse("Session expirée");
        }
        Compte compte = compteRepository.findById(jeton.getCompteId()).orElse(null);
        if (compte == null || !ServiceDroits.estActif(compte, LocalDate.now(clock))) {
            revoquerFamille(jeton.getFamille(), "compte inactif");
            throw new RafraichissementRefuse("Compte désactivé");
        }

        if (jeton.getUtiliseLe() != null) {
            return depuisLaGrace(jeton, compte, maintenant);
        }

        Duration inactiviteMax = Duration.ofMinutes(entier(Securite.INACTIVITE_MINUTES)).plus(jwtUtil.dureeAcces());
        if (jeton.getDerniereActivite() != null
                && Duration.between(jeton.getDerniereActivite(), maintenant).compareTo(inactiviteMax) > 0) {
            revoquerFamille(jeton.getFamille(), "inactivité");
            journal.connexion(TypeEvenementAcces.RAFRAICHISSEMENT_REFUSE, compte.email(), compte.getId(), "inactivité");
            throw new RafraichissementRefuse("Session expirée après inactivité");
        }

        String successeur = nouveauJeton();
        String successeurId = UUID.randomUUID().toString();
        JetonRafraichissement gagne = mongoTemplate.findAndModify(
                new Query(Criteria.where("_id").is(jeton.getId()).and("utiliseLe").is(null).and("revoque").is(false)),
                new Update().set("utiliseLe", maintenant).set("successeurId", successeurId)
                        .set("successeurChiffre", chiffrer(successeur)),
                FindAndModifyOptions.options().returnNew(true),
                JetonRafraichissement.class);
        if (gagne == null) {
            // Un autre onglet a gagné la rotation entre la lecture et l'écriture.
            JetonRafraichissement relu = repository.findById(jeton.getId())
                    .orElseThrow(() -> new RafraichissementRefuse("Session terminée"));
            return depuisLaGrace(relu, compte, maintenant);
        }
        repository.insert(JetonRafraichissement.builder()
                .id(successeurId)
                .compteId(compte.getId())
                .famille(jeton.getFamille())
                .hash(empreinte(successeur))
                .creeLe(maintenant)
                .debutSession(jeton.getDebutSession())
                .derniereActivite(maintenant)
                .expireLe(jeton.getExpireLe())
                .build());
        return new Emis(successeur, compte, Duration.between(maintenant, jeton.getExpireLe().toInstant()));
    }

    private Emis depuisLaGrace(JetonRafraichissement jeton, Compte compte, Instant maintenant) {
        Duration grace = Duration.ofSeconds(entier(Securite.GRACE_RAFRAICHISSEMENT_SECONDES));
        boolean dansLaGrace = jeton.getUtiliseLe() != null && jeton.getSuccesseurChiffre() != null
                && !Duration.between(jeton.getUtiliseLe(), maintenant).minus(grace).isPositive();
        if (dansLaGrace) {
            return new Emis(dechiffrer(jeton.getSuccesseurChiffre()), compte,
                    Duration.between(maintenant, jeton.getExpireLe().toInstant()));
        }
        revoquerFamille(jeton.getFamille(), "réutilisation");
        journal.connexion(TypeEvenementAcces.REUTILISATION_JETON, compte.email(), compte.getId(),
                "jeton de rafraîchissement réutilisé après la période de grâce : session révoquée");
        throw new RafraichissementRefuse("Session révoquée");
    }

    /** Déconnexion : révoque la famille du jeton présenté. */
    public Optional<String> revoquer(String clair) {
        if (clair == null || clair.isBlank()) {
            return Optional.empty();
        }
        return repository.findByHash(empreinte(clair)).map(j -> {
            revoquerFamille(j.getFamille(), "déconnexion");
            return j.getCompteId();
        });
    }

    /** Révoque toutes les sessions d'un compte (désactivation, sortie). */
    public void revoquerCompte(String compteId, String motif) {
        mongoTemplate.updateMulti(new Query(Criteria.where("compteId").is(compteId).and("revoque").is(false)),
                new Update().set("revoque", true).set("motifRevocation", motif), JetonRafraichissement.class);
    }

    private void revoquerFamille(String famille, String motif) {
        mongoTemplate.updateMulti(new Query(Criteria.where("famille").is(famille).and("revoque").is(false)),
                new Update().set("revoque", true).set("motifRevocation", motif), JetonRafraichissement.class);
    }

    private long entier(String cle) {
        return parametres.entierA(cle, LocalDate.now(clock));
    }

    static String nouveauJeton() {
        byte[] b = new byte[32];
        ALEA.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String empreinte(String clair) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(clair.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String chiffrer(String clair) {
        try {
            byte[] iv = new byte[12];
            ALEA.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(jwtUtil.cleDerivee("rafraichissement"), "AES"),
                    new GCMParameterSpec(128, iv));
            byte[] chiffre = c.doFinal(clair.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + chiffre.length).put(iv).put(chiffre).array());
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Chiffrement du successeur impossible", e);
        }
    }

    private String dechiffrer(String base64) {
        try {
            byte[] tout = Base64.getDecoder().decode(base64);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(jwtUtil.cleDerivee("rafraichissement"), "AES"),
                    new GCMParameterSpec(128, tout, 0, 12));
            return new String(c.doFinal(tout, 12, tout.length - 12), StandardCharsets.UTF_8);
        } catch (java.security.GeneralSecurityException e) {
            throw new RafraichissementRefuse("Session terminée");
        }
    }
}
