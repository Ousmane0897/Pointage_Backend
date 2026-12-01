package com.example.Pointage_Cleanic.config;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.migrations.ConversionDroitsAvant1g;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Ouvre une session applicative dans un test d'intégration de service.
 *
 * <p>Nécessaire dès qu'un service vérifie une habilitation ({@code HabilitationStock},
 * {@code CongeIdentiteService}…) : depuis 1g, il relit les <b>droits du compte</b> en base. Les
 * rôles d'avant 1g restent utilisables et sont convertis comme par la migration 0025 :
 * <ul>
 *   <li>{@code SUPERADMIN} : le compte de la Directrice, DIRECTION + ADMIN ;</li>
 *   <li>{@code CONTROLEUR_STOCK} : tous les drapeaux Stock et les niveaux du rôle (clôture
 *       d'inventaire, suppression d'un référentiel, documents de tous les auteurs) ;</li>
 *   <li>autre rôle : sa conversion sans drapeau.</li>
 * </ul>
 * Le cache des droits est désactivé dans les tests ({@code securite.droits.cache-secondes: 0}).
 */
public final class AuthentificationTest {

    public static final String SUPERADMIN = "SUPERADMIN";
    public static final String CONTROLEUR_STOCK = "CONTROLEUR_STOCK";

    /** Compte par défaut des tests qui ont seulement besoin d'être habilités. */
    public static final String EMAIL_SUPERADMIN = "boss@cleanic.sn";

    private static final CatalogueDroits CATALOGUE = new CatalogueDroits();

    private AuthentificationTest() {
    }

    /** Crée le compte (le remplace s'il existe) puis authentifie l'appelant sous cette identité. */
    public static void connecter(MongoTemplate mongoTemplate, String email, String role) {
        String adresse = Compte.normaliserEmail(email);
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").is(adresse)), Compte.class);
        List<String> profils = new ArrayList<>();
        if (SUPERADMIN.equalsIgnoreCase(role)) {
            profils.add(profil(mongoTemplate, Profil.DIRECTION).getId());
            profils.add(profil(mongoTemplate, Profil.ADMIN).getId());
        } else {
            Document modules = null;
            if (CONTROLEUR_STOCK.equalsIgnoreCase(role)) {
                Document stock = new Document();
                CATALOGUE.clesDuModule("stock").forEach(c -> stock.append(c.substring("stock.".length()), true));
                modules = new Document("stock", stock);
            }
            ConversionDroitsAvant1g.Resultat r = ConversionDroitsAvant1g.convertir(role, modules, CATALOGUE);
            if (!r.niveaux().isEmpty() || !r.sensibles().isEmpty()) {
                profils.add(profilDeTest(mongoTemplate, r).getId());
            }
        }
        mongoTemplate.save(Compte.builder()
                .type(TypeCompte.INTERNE)
                .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(adresse, null))
                .prenom("Test")
                .nom(role)
                .motDePasseHash("x")
                .profilIds(profils)
                .perimetre(new Compte.Perimetre())
                .actif(true)
                .creeLe(Instant.now())
                .build());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(adresse, null, List.of()));
    }

    /** Raccourci : session de la Directrice (super-admin d'avant 1g). */
    public static void connecterSuperAdmin(MongoTemplate mongoTemplate) {
        connecter(mongoTemplate, EMAIL_SUPERADMIN, SUPERADMIN);
    }

    /**
     * À appeler en {@code @AfterEach} : le {@code SecurityContextHolder} est un ThreadLocal, une
     * session laissée ouverte fuiterait sur les tests suivants du même thread.
     */
    public static void deconnecter() {
        SecurityContextHolder.clearContext();
    }

    private static Profil profil(MongoTemplate mongo, String code) {
        if (mongo.findOne(new Query(Criteria.where("code").is(code)), Profil.class) == null) {
            // Certains tests de dépôt vident la base partagée : profils de départ recréés.
            com.example.Pointage_Cleanic.security.droits.ProfilsDeDepart.tous(CATALOGUE).forEach(p -> {
                if (!mongo.exists(new Query(Criteria.where("code").is(p.getCode())), Profil.class)) {
                    mongo.insert(p);
                }
            });
        }
        Profil p = mongo.findOne(new Query(Criteria.where("code").is(code)), Profil.class);
        if (p == null) {
            throw new IllegalStateException("Profil absent : " + code + " (ChangeUnit 0024)");
        }
        return p;
    }

    private static Profil profilDeTest(MongoTemplate mongo, ConversionDroitsAvant1g.Resultat r) {
        String code = "TEST-" + Integer.toHexString(r.signature().hashCode());
        Profil existant = mongo.findOne(new Query(Criteria.where("code").is(code)), Profil.class);
        if (existant != null) {
            return existant;
        }
        return mongo.save(Profil.builder()
                .code(code)
                .libelle(code)
                .nature(NatureProfil.METIER)
                .droits(Profil.versListe(r.niveaux()))
                .droitsSensibles(r.sensibles().isEmpty() ? EnumSet.noneOf(DroitSensible.class) : EnumSet.copyOf(r.sensibles()))
                .actif(true)
                .origine(Profil.ORIGINE_SAISIE)
                .creeLe(Instant.now())
                .build());
    }
}
