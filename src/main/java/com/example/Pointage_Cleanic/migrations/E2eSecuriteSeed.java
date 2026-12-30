package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Essais de bout en bout de 1k (ChangeUnit {@code 9108}, profil {@code e2e}, base dont le nom se
 * termine par {@code _e2e}). Le profil e2e active la double authentification avec le fournisseur
 * factice ; ce jeu :
 * <ul>
 *   <li>donne un numéro de sécurité aux comptes d'essai qui l'exigent déjà (Directrice : DIRECTION ;
 *       {@value E2eTiersSeed#EMAIL_FINANCES} : RESPONSABLE_FINANCES), sans quoi leur connexion serait
 *       refusée (403 {@code TELEPHONE_REQUIS}) ;</li>
 *   <li>crée deux comptes EXTERNES dédiés aux parcours du second facteur : {@value #EMAIL_SECURITE}
 *       (COMPTABLE : réussite, renvoi) et {@value #EMAIL_VERROU} (CAISSIER : trois codes faux, puis
 *       verrouillage ; il reste verrouillé jusqu'au lancement suivant) ;</li>
 *   <li>relève les limites d'envoi à leur borne haute (le jeu entier connecte la Directrice une
 *       vingtaine de fois ; la base, donc le journal {@code sms_envoyes}, repart de zéro à chaque
 *       lancement) et ramène le délai entre deux envois à {@value #DELAI_RENVOI_SECONDES} s (le
 *       parcours du renvoi n'attend pas 60 s réelles ; la valeur de départ, 60 s, ne change pas
 *       hors de ce profil).</li>
 * </ul>
 * Numéros fictifs ({@code +22177000990x}), jamais attribués à une personne réelle du jeu.
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eSecuriteSeed {

    public static final String EMAIL_SECURITE = "securite@e2e.pointic.test";
    public static final String EMAIL_VERROU = "verrou@e2e.pointic.test";
    public static final String TELEPHONE_DIRECTRICE = "+221770009901";
    public static final String TELEPHONE_FINANCES = "+221770009902";
    public static final String TELEPHONE_SECURITE = "+221770009903";
    public static final String TELEPHONE_VERROU = "+221770009904";
    public static final long DELAI_RENVOI_SECONDES = 3L;

    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final EcrivainParametresMigration parametres;
    private final Clock clock;

    @Value("${E2E_STOCK_PASSWORD:}")
    private String motDePasseComptes;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        LocalDate hier = LocalDate.now(clock).minusDays(1);

        numero(E2eComptesSeed.EMAIL_DIRECTRICE, TELEPHONE_DIRECTRICE);
        numero(E2eTiersSeed.EMAIL_FINANCES, TELEPHONE_FINANCES);

        String hash = passwordEncoder.encode(E2eGardeFou.exiger("E2E_STOCK_PASSWORD", motDePasseComptes));
        compte(EMAIL_SECURITE, "Fatou", "Diallo", "Comptable", "COMPTABLE", TELEPHONE_SECURITE, hash);
        compte(EMAIL_VERROU, "Mamadou", "Ba", "Caissier", "CAISSIER", TELEPHONE_VERROU, hash);

        String motif = "Essais e2e 1k : limites d'envoi relevées et renvoi rapproché (base remise à zéro à chaque lancement)";
        parametres.ecrire(DefinitionsParametres.Securite.CODE_ENVOIS_PAR_COMPTE_HEURE, 50L, hier, OrigineVersion.MIGRATION, motif);
        parametres.ecrire(DefinitionsParametres.Securite.CODE_ENVOIS_PAR_NUMERO_JOUR, 100L, hier, OrigineVersion.MIGRATION, motif);
        parametres.ecrire(DefinitionsParametres.Securite.CODE_DELAI_RENVOI_SECONDES, DELAI_RENVOI_SECONDES, hier,
                OrigineVersion.MIGRATION, motif);
        log.info("Profil e2e : jeu de départ 1k créé (numéros de sécurité, comptes du second facteur, limites d'envoi, délai de renvoi).");
    }

    private void numero(String email, String telephone) {
        long modifies = mongoTemplate.updateFirst(new Query(Criteria.where("identifiants.email").is(email)),
                new Update().set("identifiants.telephone", telephone).set("doubleAuthentification", true),
                Compte.class).getModifiedCount();
        if (modifies != 1) {
            throw new IllegalStateException("Compte d'essai absent : " + email + " (ChangeUnits 9101 et 9106)");
        }
    }

    private void compte(String email, String prenom, String nom, String poste, String codeProfil,
                        String telephone, String hash) {
        Profil profil = mongoTemplate.findOne(new Query(Criteria.where("code").is(codeProfil)), Profil.class);
        if (profil == null || !profil.isDoubleAuthentification()) {
            throw new IllegalStateException("Profil " + codeProfil + " absent ou sans double authentification (0024)");
        }
        mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.EXTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, telephone))
                .prenom(prenom).nom(nom).poste(poste)
                .dateExpiration(LocalDate.now(clock).plusYears(1))
                .motDePasseHash(hash)
                .profilIds(new ArrayList<>(List.of(profil.getId())))
                .perimetre(new Compte.Perimetre()).actif(true).mustChangePassword(false).aRelier(false)
                .doubleAuthentification(true)
                .creeLe(clock.instant()).build());
    }
}
