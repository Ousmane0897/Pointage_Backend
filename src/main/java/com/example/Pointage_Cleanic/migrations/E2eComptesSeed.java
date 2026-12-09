package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Comptes des essais de bout en bout (profil {@code e2e} seulement, jamais en production), sur le
 * modèle {@code comptes} de 1g :
 * <ul>
 *   <li>{@value #EMAIL_DIRECTRICE} : DIRECTION + ADMIN (la Directrice Générale) ;</li>
 *   <li>{@value #EMAIL_STOCK} : les droits d'avant 1g d'un contrôleur de stock avec tous les
 *       drapeaux {@code stock.*} (conversion de la migration 0025) ;</li>
 *   <li>{@value #EMAIL_LIMITE} : un seul module (catalogue et état du stock), sans le droit
 *       sensible PRIX_ACHAT (champ sensible masqué) ;</li>
 *   <li>{@value #EMAIL_ADMIN} : ADMIN seul (administrateur désigné, qui ne peut attribuer ni
 *       ADMIN ni DIRECTION) ;</li>
 *   <li>une fiche du Personnel sans compte ({@value #EMAIL_RECRUE}), à partir de laquelle la
 *       Directrice crée un compte.</li>
 * </ul>
 * Mots de passe lus dans {@code E2E_SUPERADMIN_PASSWORD} (Directrice) et {@code E2E_STOCK_PASSWORD}
 * (les autres comptes) : jamais dans le code. Base refusée si son nom ne contient pas {@code e2e}
 * ({@link E2eGardeFou}).
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eComptesSeed {

    public static final String EMAIL_DIRECTRICE = "directrice@e2e.pointic.test";
    public static final String EMAIL_STOCK = "stock@e2e.pointic.test";
    public static final String EMAIL_LIMITE = "limite@e2e.pointic.test";
    public static final String EMAIL_ADMIN = "admin@e2e.pointic.test";
    public static final String EMAIL_RECRUE = "recrue@e2e.pointic.test";
    public static final String DOSSIER_RECRUE = "e2e-dossier-recrue";

    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final CatalogueDroits catalogue;
    private final Clock clock;

    @Value("${E2E_SUPERADMIN_PASSWORD:}")
    private String motDePasseDirectrice;

    @Value("${E2E_STOCK_PASSWORD:}")
    private String motDePasseComptes;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        String hashDirectrice = passwordEncoder.encode(E2eGardeFou.exiger("E2E_SUPERADMIN_PASSWORD", motDePasseDirectrice));
        String hashComptes = passwordEncoder.encode(E2eGardeFou.exiger("E2E_STOCK_PASSWORD", motDePasseComptes));

        Profil direction = profil(Profil.DIRECTION);
        Profil admin = profil(Profil.ADMIN);

        Document stockComplet = new Document();
        catalogue.clesDuModule("stock").forEach(c -> stockComplet.append(c.substring("stock.".length()), true));
        ConversionDroitsAvant1g.Resultat controleur = ConversionDroitsAvant1g.convertir(
                "CONTROLEUR_STOCK", new Document("stock", stockComplet), catalogue);
        Profil profilStock = creerProfil("E2E-STOCK", "Essais e2e : contrôleur de stock (droits d'avant 1g)",
                controleur.niveaux(), controleur.sensibles());

        Map<String, NiveauDroit> limite = new LinkedHashMap<>();
        limite.put("stock.catalogue", NiveauDroit.SAISIE);
        limite.put("stock.etatStock", NiveauDroit.LECTURE);
        Profil profilLimite = creerProfil("E2E-LIMITE", "Essais e2e : catalogue seul, sans prix d'achat",
                limite, EnumSet.noneOf(DroitSensible.class));

        compte(EMAIL_DIRECTRICE, "Directrice", "Essai", hashDirectrice, List.of(direction.getId(), admin.getId()));
        compte(EMAIL_STOCK, "Stock", "Essai", hashComptes, List.of(profilStock.getId()));
        compte(EMAIL_LIMITE, "Limité", "Essai", hashComptes, List.of(profilLimite.getId()));
        compte(EMAIL_ADMIN, "Admin", "Essai", hashComptes, List.of(admin.getId()));

        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", DOSSIER_RECRUE)
                .append("matricule", "E2E-0001")
                .append("nom", "Recrue")
                .append("prenom", "Essai")
                .append("email", EMAIL_RECRUE)
                .append("poste", "Assistant(e)")
                .append("departement", "Administration")
                .append("statut", "ACTIF"));
        log.info("Profil e2e : comptes d'essai créés ({}, {}, {}, {}) et fiche {}.",
                EMAIL_DIRECTRICE, EMAIL_STOCK, EMAIL_LIMITE, EMAIL_ADMIN, EMAIL_RECRUE);
    }

    private Profil profil(String code) {
        Profil p = mongoTemplate.findOne(new Query(Criteria.where("code").is(code)), Profil.class);
        if (p == null) {
            throw new IllegalStateException("Profil " + code + " absent (ChangeUnit 0024)");
        }
        return p;
    }

    private Profil creerProfil(String code, String libelle, Map<String, NiveauDroit> droits, java.util.Set<DroitSensible> sensibles) {
        return mongoTemplate.insert(Profil.builder()
                .code(code)
                .libelle(libelle)
                .nature(NatureProfil.METIER)
                .droits(Profil.versListe(droits))
                .droitsSensibles(sensibles.isEmpty() ? EnumSet.noneOf(DroitSensible.class) : EnumSet.copyOf(sensibles))
                .actif(true)
                .origine(Profil.ORIGINE_SAISIE)
                .creeLe(clock.instant())
                .build());
    }

    private void compte(String email, String nom, String prenom, String hash, List<String> profils) {
        mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.INTERNE)
                .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, null))
                .prenom(prenom)
                .nom(nom)
                .motDePasseHash(hash)
                .profilIds(new ArrayList<>(profils))
                .perimetre(new Compte.Perimetre())
                .actif(true)
                .mustChangePassword(false)
                .aRelier(true)
                .creeLe(clock.instant())
                .build());
    }
}
