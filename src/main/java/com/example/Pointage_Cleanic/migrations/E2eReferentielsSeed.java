package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.terrain.AlerteService;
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
import java.util.List;
import java.util.Map;

/**
 * Essais de bout en bout du lot 1 / 1d (ChangeUnit {@code 9103}, profil {@code e2e}, base dont le
 * nom contient « e2e ») : de quoi remplir les écrans de rapprochement, d'affectation par site et le
 * parcours de l'alerte escaladée à la Direction.
 *
 * <ul>
 *   <li>deux sites avec GPS et rayon ; fiches d'Exploitation affectées par {@code siteId} ; affectations
 *       Terrain du jour ;</li>
 *   <li>une fiche pour la Directrice (même e-mail que son compte : la 0034 la rattache) ; destinataires
 *       d'escalade désignant cette fiche ; une alerte au niveau {@code DIRECTION_GENERALE} ;</li>
 *   <li>un compte RH ({@code RESPONSABLE_RH}) qui tranche les cas du Personnel ;</li>
 *   <li>comptes à relier : par matricule, par e-mail, par téléphone (rattachés), sans fiche,
 *       critères contradictoires, fiches multiples (cas à l'écran) ;</li>
 *   <li>deux fiches au même téléphone, deux au même nom et à la même date de naissance (cas « doublon ») ; fiches legacy
 *       univoque, rapprochement faible et orpheline (archive).</li>
 * </ul>
 * Puis les migrations 0031, 0032 et 0034 sont rejouées, comme au basculement.
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eReferentielsSeed {

    public static final String EMAIL_RH = "rh@e2e.pointic.test";
    public static final String SITE_1 = "e2e-site-1";
    public static final String SITE_2 = "e2e-site-2";
    public static final String DOSSIER_DIRECTRICE = "e2e-dossier-directrice";
    public static final String DOSSIER_AGENT_1 = "e2e-dossier-agent-1";
    public static final String DOSSIER_AGENT_2 = "e2e-dossier-agent-2";
    public static final String ALERTE_DIRECTION = "e2e-alerte-direction";
    private static final String DOSSIERS = "dossiers_employes";

    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final EcrivainParametresMigration parametres;
    private final DossiersNormalisationMigration normalisation;
    private final EmployesLegacyMigration legacy;
    private final ComptesRapprochementMigration comptes;
    private final Clock clock;

    @Value("${E2E_STOCK_PASSWORD:}")
    private String motDePasseComptes;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        String hash = passwordEncoder.encode(E2eGardeFou.exiger("E2E_STOCK_PASSWORD", motDePasseComptes));
        LocalDate aujourdhui = LocalDate.now(clock);

        // Sites avec GPS et rayon
        mongoTemplate.getCollection("sites_clients").insertMany(List.of(
                site(SITE_1, "E2E-S1", "Siège essai", 14.6928, -17.4467),
                site(SITE_2, "E2E-S2", "Entrepôt essai", 14.7167, -17.4677)));

        // Fiches : Directrice, agents d'Exploitation affectés par siteId
        inserer(fiche(DOSSIER_DIRECTRICE, "E2E-DG", "Directrice", "Essai", "Directrice générale", "Direction")
                .append("email", E2eComptesSeed.EMAIL_DIRECTRICE));
        inserer(fiche(DOSSIER_AGENT_1, "E2E-A01", "Diop", "Moussa", "Agent de propreté", "Exploitation")
                .append("agentId", "9101").append("telephone", "+221770000001")
                .append("email", "moussa.diop@e2e.pointic.test")
                .append("superieurHierarchiqueId", DOSSIER_DIRECTRICE)
                // Identité complète : le parcours affectation-site.spec traverse l'assistant de la fiche.
                .append("numeroIdentification", "1751199000101").append("dateNaissance", LocalDate.of(1990, 1, 15))
                .append("genre", "HOMME").append("nationalite", "Sénégalaise").append("situationMatrimoniale", "CELIBATAIRE")
                // Date d'embauche : champ Mongo historique « dateEntree » (DossierEmploye.dateEmbauche).
                .append("dateEntree", LocalDate.of(2020, 3, 1)).append("adresse", "Pikine, Dakar")
                .append("affectations", List.of(affectation(SITE_1, "Siège essai"))));
        inserer(fiche(DOSSIER_AGENT_2, "E2E-A02", "Fall", "Aminata", "Agent de propreté", "Exploitation")
                .append("agentId", "9102").append("telephone", "+221770000002")
                // E-mail exigé par l'étape « Contacts » de l'assistant (pas par le serveur).
                .append("email", "aminata.fall@e2e.pointic.test")
                // Identité complète (correctifs e2e 1d-2) : le parcours du supérieur traverse l'assistant de la fiche.
                .append("numeroIdentification", "2751199000202").append("dateNaissance", LocalDate.of(1993, 6, 2))
                .append("genre", "FEMME").append("nationalite", "Sénégalaise").append("situationMatrimoniale", "MARIE")
                .append("dateEntree", LocalDate.of(2021, 9, 1)).append("adresse", "Guédiawaye, Dakar")
                .append("affectations", List.of(affectation(SITE_2, "Entrepôt essai"))));
        mongoTemplate.getCollection("terrain_affectations").insertMany(List.of(
                affectationTerrain("e2e-aff-1", DOSSIER_AGENT_1, "E2E-A01", "Moussa Diop", SITE_1, "E2E-S1", "Siège essai", aujourdhui),
                affectationTerrain("e2e-aff-2", DOSSIER_AGENT_2, "E2E-A02", "Aminata Fall", SITE_2, "E2E-S2", "Entrepôt essai", aujourdhui)));

        // Escalade : la Directrice au niveau Direction générale ; une alerte escaladée jusqu'à elle
        parametres.ecrire(DefinitionsParametres.Escalade.DESTINATAIRES,
                AlerteService.destinataires(List.of(), List.of(), List.of(DOSSIER_DIRECTRICE)),
                aujourdhui.minusDays(1), OrigineVersion.MIGRATION, "Essais e2e 1d : escalade à la Directrice");
        LocalDateTime maintenant = LocalDateTime.now(clock);
        mongoTemplate.getCollection("terrain_alertes").insertOne(new Document("_id", ALERTE_DIRECTION)
                .append("type", "ABSENCE").append("niveauActuel", "DIRECTION_GENERALE").append("statut", "ESCALADEE")
                .append("employeId", DOSSIER_AGENT_2).append("employeMatricule", "E2E-A02").append("employeNom", "Aminata Fall")
                .append("siteId", SITE_2).append("siteNom", "Entrepôt essai").append("affectationId", "e2e-aff-2")
                .append("dateEvenement", maintenant.minusHours(3)).append("dateDetection", maintenant.minusHours(3))
                .append("historiqueEscalade", List.of(
                        new Document("niveau", "RESPONSABLE_OPERATIONNEL").append("dateEscalade", maintenant.minusHours(2)).append("motif", "Sans réponse"),
                        new Document("niveau", "DIRECTION_GENERALE").append("destinataireId", DOSSIER_DIRECTRICE)
                                .append("destinataireNom", "Essai Directrice").append("dateEscalade", maintenant.minusHours(1)).append("motif", "Sans réponse")))
                .append("destinataireActuelId", DOSSIER_DIRECTRICE).append("destinataireActuelNom", "Essai Directrice")
                .append("createdAt", maintenant.minusHours(3)).append("updatedAt", maintenant.minusHours(1)));

        // Compte RH : tranche les cas du Personnel
        Profil rh = mongoTemplate.findOne(new Query(Criteria.where("code").is("RESPONSABLE_RH")), Profil.class);
        if (rh == null) {
            throw new IllegalStateException("Profil RESPONSABLE_RH absent (ChangeUnit 0024)");
        }
        compte(EMAIL_RH, null, hash, List.of(rh.getId()), false);

        // Comptes à relier (0034)
        inserer(fiche("e2e-f-mat", "E2E-M01", "Sarr", "Ibrahima", "Comptable", "Administration"));
        inserer(fiche("e2e-f-mail", "E2E-M02", "Ba", "Fatou", "Assistante", "Administration").append("email", "fatou.ba@e2e.pointic.test"));
        inserer(fiche("e2e-f-tel", "E2E-M03", "Gueye", "Ousseynou", "Chef d'équipe", "Exploitation").append("telephone", "+221770000103"));
        inserer(fiche("e2e-f-contra-1", "E2E-M04", "Faye", "Khady", "Assistante", "Administration").append("email", "khady.faye@e2e.pointic.test"));
        inserer(fiche("e2e-f-contra-2", "E2E-M05", "Faye", "Khadija", "Agent", "Exploitation").append("telephone", "+221770000105"));
        inserer(fiche("e2e-f-multi-1", "E2E-M06", "Sow", "Mariama", "Assistante", "Administration").append("email", "m.sow@e2e.pointic.test"));
        inserer(fiche("e2e-f-multi-2", "E2E-M07", "Sow", "Mamadou", "Magasinier", "Logistique").append("email", "M.Sow@e2e.pointic.test "));
        String rkMat = compte("ancien.compta@e2e.pointic.test", null, "!", List.of(), true);
        mongoTemplate.getCollection("archive_utilisateur").insertOne(new Document("_id", new org.bson.types.ObjectId(rkMat)).append("matricule", "E2E-M01"));
        compte("fatou.ba@e2e.pointic.test", null, "!", List.of(), true);
        compte("chef.equipe@e2e.pointic.test", "770000103", "!", List.of(), true);
        compte("sans.fiche@e2e.pointic.test", null, "!", List.of(), true);
        compte("khady.faye@e2e.pointic.test", "77 000 01 05", "!", List.of(), true);
        compte("m.sow@e2e.pointic.test", null, "!", List.of(), true);

        // Doublons (0031) : même téléphone sous deux écritures, même nom et même date de naissance
        inserer(fiche("e2e-f-tel-a", "E2E-T01", "Ndiaye", "Cheikh", "Agent", "Exploitation").append("telephone", "77 000 01 10"));
        inserer(fiche("e2e-f-tel-b", "E2E-T02", "Ndiaye", "Codou", "Agent", "Exploitation").append("telephone", "770000110"));
        inserer(fiche("e2e-f-dup-a", "E2E-D01", "Kane", "Ousmane", "Agent", "Exploitation").append("dateNaissance", LocalDate.of(1990, 5, 4)));
        inserer(fiche("e2e-f-dup-b", "E2E-D02", "KANE", "Ousmane", "Agent", "Exploitation").append("dateNaissance", LocalDate.of(1990, 5, 4)));

        // Legacy (0032), déjà archivé par la 0033 : univoque, faible, orphelin
        mongoTemplate.getCollection("archive_employes_complet").insertMany(List.of(
                new Document("_id", "e2e-leg-1").append("agentId", "9101").append("nom", "Diop").append("prenom", "Moussa")
                        .append("adresse", "Pikine"),
                new Document("_id", "e2e-leg-2").append("nom", "Fall").append("prenom", "Aminata Bis")
                        .append("telephone1", "770000002"),
                new Document("_id", "e2e-leg-3").append("nom", "Inconnu").append("prenom", "Ancien")
                        .append("matricule", "OLD-999")));

        normalisation.executer(Map.of());
        legacy.executer(Map.of());
        comptes.executer(Map.of());
        log.info("Profil e2e : jeu 1d créé (sites, fiches, alerte escaladée, cas de rapprochement).");
    }

    private void inserer(Document fiche) {
        mongoTemplate.getCollection(DOSSIERS).insertOne(fiche);
    }

    private static Document fiche(String id, String matricule, String nom, String prenom, String poste, String departement) {
        return new Document("_id", id).append("matricule", matricule).append("nom", nom).append("prenom", prenom)
                .append("poste", poste).append("departement", departement).append("statut", "ACTIF").append("version", 0L);
    }

    private static Document site(String id, String code, String nom, double lat, double lng) {
        return new Document("_id", id).append("code", code).append("nom", nom).append("ville", "Dakar")
                .append("coordonnees", new Document("latitude", lat).append("longitude", lng))
                .append("rayonToleranceM", 150).append("actif", true).append("version", 0L);
    }

    private static Document affectation(String siteId, String nom) {
        return new Document("id", siteId + "-aff").append("siteId", siteId).append("site", nom)
                .append("dateEntree", LocalDate.of(2020, 3, 1)).append("joursTravail", "LUN_VEN")
                .append("horaireDebut", "07:00").append("horaireFin", "15:00");
    }

    private static Document affectationTerrain(String id, String employeId, String matricule, String nom, String siteId,
                                               String siteCode, String siteNom, LocalDate jour) {
        return new Document("_id", id).append("employeId", employeId).append("employeMatricule", matricule)
                .append("employeNom", nom).append("siteId", siteId).append("siteCode", siteCode).append("siteNom", siteNom)
                .append("dateDebut", jour.atTime(7, 0)).append("dateFin", jour.atTime(15, 0)).append("statut", "PLANIFIEE")
                .append("createdAt", jour.atStartOfDay()).append("updatedAt", jour.atStartOfDay());
    }

    private String compte(String email, String telephone, String hash, List<String> profils, boolean aRelier) {
        return mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.INTERNE)
                .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, telephone))
                .prenom("Essai").nom(aRelier ? "Ancien compte" : "RH")
                .motDePasseHash(hash)
                .profilIds(new ArrayList<>(profils))
                .perimetre(new Compte.Perimetre())
                .actif(true)
                .mustChangePassword(false)
                .aRelier(aRelier)
                .creeLe(clock.instant())
                .build()).getId();
    }
}
