package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Essais de bout en bout de 1d-2 (ChangeUnit {@code 9104}, profil {@code e2e}, base dont le nom contient
 * « e2e ») : de quoi exercer les écrans dont l'identité vient désormais de la fiche du Personnel.
 *
 * <ul>
 *   <li>une fiche de chargée de formation et son compte RH, <b>relié à la fiche</b> (évaluateur,
 *       validateur et contrôleur pris du jeton) ;</li>
 *   <li>une formation INTERNE (formatrice = cette fiche, nom recopié) et une session planifiée ;</li>
 *   <li>une grille d'évaluation active ; un bulletin calculé (brouillon) de l'agent 1 à valider ;</li>
 *   <li>un lot de production en attente de contrôle ; un matériel en service sur le site 1 ;</li>
 *   <li>une fiche de technicienne qualité et son compte, <b>relié à la fiche</b>, profil {@code E2E-QUALITE-MATERIEL}
 *       (SAISIE sur {@code productionChimie.controleQualite} et {@code terrain.materiel}, LECTURE sur
 *       {@code productionChimie.lots}, où l'écran revient après le contrôle) : contrôleur chimie par défaut
 *       et maintenance programmée.</li>
 * </ul>
 * Les sanctions se saisissent sur les fiches d'agents du jeu {@code 9103}.
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eConvergenceSeed {

    public static final String EMAIL_RH_FORMATION = "formation@e2e.pointic.test";
    public static final String DOSSIER_FORMATRICE = "e2e-dossier-formatrice";
    public static final String FORMATION = "e2e-formation-interne";
    public static final String SESSION = "e2e-session-formation";
    public static final String GRILLE = "e2e-grille-evaluation";
    public static final String BULLETIN = "e2e-bulletin-agent-1";
    public static final String LOT = "e2e-lot-a-controler";
    public static final String GRILLE_CHIMIE = "e2e-grille-controle-detergent";
    public static final String MATERIEL = "e2e-materiel-1";
    public static final String EMAIL_QUALITE = "qualite@e2e.pointic.test";
    public static final String DOSSIER_QUALITE = "e2e-dossier-qualite";
    public static final String PROFIL_QUALITE = "E2E-QUALITE-MATERIEL";

    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Value("${E2E_STOCK_PASSWORD:}")
    private String motDePasseComptes;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        String hash = passwordEncoder.encode(E2eGardeFou.exiger("E2E_STOCK_PASSWORD", motDePasseComptes));
        LocalDate aujourdhui = LocalDate.now(clock);
        LocalDateTime maintenant = LocalDateTime.now(clock);

        // Fiche de la chargée de formation et son compte RH, relié à la fiche (identité lue dans la fiche)
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", DOSSIER_FORMATRICE)
                .append("matricule", "E2E-RH01").append("nom", "Sarr").append("prenom", "Ndeye")
                .append("poste", "Chargée de formation").append("departement", "Ressources humaines")
                .append("email", EMAIL_RH_FORMATION).append("superieurHierarchiqueId", E2eReferentielsSeed.DOSSIER_DIRECTRICE)
                .append("statut", "ACTIF").append("version", 0L));
        Profil rh = mongoTemplate.findOne(new Query(Criteria.where("code").is("RESPONSABLE_RH")), Profil.class);
        if (rh == null) {
            throw new IllegalStateException("Profil RESPONSABLE_RH absent (ChangeUnit 0024)");
        }
        mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.INTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(EMAIL_RH_FORMATION, null))
                .employeId(DOSSIER_FORMATRICE)
                .motDePasseHash(hash).profilIds(new ArrayList<>(List.of(rh.getId())))
                .perimetre(new Compte.Perimetre()).actif(true).mustChangePassword(false).aRelier(false)
                .creeLe(clock.instant()).build());

        // Formation INTERNE (formatrice = la fiche, nom recopié) et une session planifiée
        mongoTemplate.getCollection("formations").insertOne(new Document("_id", FORMATION)
                .append("titre", "Sécurité des produits d'entretien").append("description", "Formation interne d'essai")
                .append("dureeHeures", 4).append("typeFormateur", "INTERNE")
                .append("formateurEmployeId", DOSSIER_FORMATRICE).append("formateurNom", "Ndeye Sarr")
                .append("coutFcfa", 0L).append("actif", true).append("dateCreation", aujourdhui));
        mongoTemplate.getCollection("sessions_formation").insertOne(new Document("_id", SESSION)
                .append("formationId", FORMATION).append("formationTitre", "Sécurité des produits d'entretien")
                .append("dateDebut", aujourdhui.plusDays(14)).append("dateFin", aujourdhui.plusDays(14))
                .append("lieu", "Siège essai").append("capaciteMax", 10).append("participantsInscrits", 0)
                .append("statut", "PLANIFIEE"));

        // Grille d'évaluation active
        mongoTemplate.getCollection("grilles_evaluation").insertOne(new Document("_id", GRILLE)
                .append("titre", "Évaluation annuelle des agents").append("description", "Grille d'essai")
                .append("postesConcernes", List.of("Agent de propreté")).append("departementsConcernes", List.of("Exploitation"))
                .append("criteres", List.of(
                        new Document("code", "QUAL").append("libelle", "Qualité du travail").append("poids", 60).append("categorie", "TECHNIQUE"),
                        new Document("code", "PONC").append("libelle", "Ponctualité").append("poids", 40).append("categorie", "COMPORTEMENTAL")))
                .append("actif", true).append("dateCreation", aujourdhui).append("version", 0L));

        // Bulletin calculé (brouillon) de l'agent 1, mois précédent
        LocalDate moisPrecedent = aujourdhui.minusMonths(1);
        mongoTemplate.getCollection("bulletins_paie").insertOne(new Document("_id", BULLETIN)
                .append("employeId", E2eReferentielsSeed.DOSSIER_AGENT_1).append("matricule", "E2E-A01")
                .append("nom", "Diop").append("prenom", "Moussa").append("poste", "Agent de propreté").append("departement", "Exploitation")
                .append("periode", new Document("mois", moisPrecedent.getMonthValue()).append("annee", moisPrecedent.getYear()))
                .append("joursTravailles", 22).append("joursAbsence", 0).append("joursConge", 0)
                .append("salaireBrut", 150000L).append("totalCotisationsSalariales", 12000L).append("totalCotisationsPatronales", 25000L)
                .append("impotRevenu", 0L).append("trimf", 300L).append("netAPayer", 137700L).append("coutTotalEmployeur", 175000L)
                .append("statut", "BROUILLON").append("dateCalcul", aujourdhui).append("lignes", List.of()));

        // Lot en attente de contrôle ; matériel en service sur le site 1
        // Grille de contrôle du « Détergent essai » (correctifs e2e 1d-2) : sans elle, l'écran du contrôle
        // n'affiche que « Aucune grille de contrôle ». Un test non obligatoire : le contrôle s'enregistre sans mesure.
        mongoTemplate.getCollection("production_chimie_grilles_controle").insertOne(new Document("_id", GRILLE_CHIMIE)
                .append("produitNom", "Détergent essai")
                .append("tests", List.of(new Document("libelle", "pH").append("parametre", "PH").append("valeurCible", "7")
                        .append("toleranceMin", 6.5).append("toleranceMax", 7.5).append("obligatoire", false)
                        .append("type", "NUMERIQUE")))
                .append("actif", true).append("createdAt", maintenant).append("updatedAt", maintenant));
        mongoTemplate.getCollection("production_chimie_lots").insertOne(new Document("_id", LOT)
                .append("numero", "LOT-E2E-0001").append("produitNom", "Détergent essai")
                .append("dateFabrication", maintenant.minusDays(1)).append("datePeremption", aujourdhui.plusYears(1))
                .append("quantiteProduite", 100.0).append("uniteProduite", "KG")
                .append("statutControle", "EN_ATTENTE_CONTROLE").append("statutStock", "EN_PRODUCTION")
                .append("createdAt", maintenant.minusDays(1)));
        mongoTemplate.getCollection("terrain_materiel").insertOne(new Document("_id", MATERIEL)
                .append("code", "E2E-MAT-1").append("nom", "Autolaveuse essai").append("type", "AUTOLAVEUSE")
                .append("siteAffecteId", E2eReferentielsSeed.SITE_1).append("siteAffecteNom", "Siège essai")
                .append("statut", "EN_SERVICE").append("intervalleMaintenanceJours", 90)
                .append("createdAt", maintenant).append("updatedAt", maintenant));
        // Technicienne qualité : fiche, profil de saisie (contrôle chimie, matériel Terrain) et compte relié à la fiche
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", DOSSIER_QUALITE)
                .append("matricule", "E2E-Q01").append("nom", "Fall").append("prenom", "Awa")
                .append("poste", "Technicienne qualité").append("departement", "Production")
                .append("email", EMAIL_QUALITE).append("superieurHierarchiqueId", E2eReferentielsSeed.DOSSIER_DIRECTRICE)
                .append("statut", "ACTIF").append("version", 0L));
        Map<String, NiveauDroit> droits = new LinkedHashMap<>();
        droits.put("productionChimie.controleQualite", NiveauDroit.SAISIE);
        droits.put("productionChimie.lots", NiveauDroit.LECTURE);
        droits.put("terrain.materiel", NiveauDroit.SAISIE);
        Profil qualite = mongoTemplate.insert(Profil.builder()
                .code(PROFIL_QUALITE).libelle("Essai : contrôle qualité chimie et matériel Terrain")
                .nature(NatureProfil.METIER).droits(Profil.versListe(droits))
                .droitsSensibles(EnumSet.noneOf(DroitSensible.class))
                .actif(true).origine(Profil.ORIGINE_SAISIE).creeLe(clock.instant()).build());
        mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.INTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(EMAIL_QUALITE, null))
                .employeId(DOSSIER_QUALITE)
                .motDePasseHash(hash).profilIds(new ArrayList<>(List.of(qualite.getId())))
                .perimetre(new Compte.Perimetre()).actif(true).mustChangePassword(false).aRelier(false)
                .creeLe(clock.instant()).build());
        log.info("Profil e2e : jeu 1d-2 créé (formation, session, grille, bulletin, lot, matériel, comptes RH formation et qualité).");
    }
}
