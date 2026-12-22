package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.commercial.StatutClient;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.pieces.TypePiece;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.commercial.SiteContrat;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.pieces.AuteurInstantane;
import com.example.Pointage_Cleanic.entities.pieces.PieceBase;
import com.example.Pointage_Cleanic.Enum.rh.RegimeIpres;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import com.example.Pointage_Cleanic.entities.stockv2.Chantier;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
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
 * Essais de bout en bout de 1f (ChangeUnit {@code 9106}, profil {@code e2e}, base dont le nom contient
 * « e2e ») : de quoi exercer les référentiels client et fournisseur, le contrat client, la grille
 * des salaires datée et les « Cas à trancher » des tiers et des champs de paie.
 *
 * <ul>
 *   <li>deux comptes EXTERNES aux profils de départ : {@value #EMAIL_COMMERCIAL}
 *       ({@code RESPONSABLE_COMMERCIAL}, sans {@code CA_SITES} : le montant du contrat lui est masqué)
 *       et {@value #EMAIL_FINANCES} ({@code RESPONSABLE_FINANCES}) ;</li>
 *   <li>un client sous contrat, un prospect, deux fournisseurs ;</li>
 *   <li>un contrat en brouillon du client, qui liste le site {@code E2E-S1} (à valider : numéro {@code CTR-}) ;</li>
 *   <li>une grille {@value #CODE_GRILLE} à deux versions : l'une en vigueur depuis un an, l'autre au
 *       1er du mois prochain (annulable) ;</li>
 *   <li>cas à trancher ouverts par les migrations elles-mêmes, comme au basculement : deux chantiers
 *       aux clients écrits de deux façons proches (0049, {@code TIERS_PROCHE}), deux articles aux
 *       fournisseurs proches (0050) ; une grille {@value #CODE_GRILLE_REPRISE} aux champs de paie mis de
 *       côté (n° IPRES, RIB, banque) avec un seul employé actif rattaché (0052, {@code CHAMP_PAIE_A_TRANCHER}),
 *       tranchés par {@code rh@} (VALIDATION {@code rh.grilleSalariale}).</li>
 * </ul>
 * Rejouée après les jeux {@code 9102} et {@code 9103}, la 0049 rattache aussi le site d'essai du Stock à
 * une fiche client créée depuis sa raison sociale, comme en production.
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eTiersSeed {

    public static final String EMAIL_COMMERCIAL = "commercial@e2e.pointic.test";
    public static final String EMAIL_FINANCES = "finances@e2e.pointic.test";
    public static final String CLIENT_ALPHA = "e2e-client-alpha";
    public static final String CLIENT_PROSPECT = "e2e-client-prospect";
    public static final String FOURNISSEUR_CHIMIE = "e2e-fournisseur-chimie";
    public static final String FOURNISSEUR_MATERIEL = "e2e-fournisseur-materiel";
    public static final String CONTRAT_BROUILLON = "e2e-contrat-brouillon";
    public static final String GRILLE = "e2e-grille-datee";
    public static final String CODE_GRILLE = "E2E-GRILLE";
    public static final String GRILLE_REPRISE = "e2e-grille-reprise";
    public static final String CODE_GRILLE_REPRISE = "E2E-GRILLE-REPRISE";
    public static final String DOSSIER_PAIE = "e2e-dossier-paie";

    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final CodesTiers codes;
    private final ClientsRepriseMigration clients;
    private final FournisseursRepriseMigration fournisseurs;
    private final GrilleChampsPaieMigration champsPaie;
    private final Clock clock;

    @Value("${E2E_STOCK_PASSWORD:}")
    private String motDePasseComptes;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        LocalDateTime maintenant = LocalDateTime.now(clock);
        LocalDate aujourdhui = LocalDate.now(clock);

        String hash = passwordEncoder.encode(E2eGardeFou.exiger("E2E_STOCK_PASSWORD", motDePasseComptes));
        compte(EMAIL_COMMERCIAL, "Awa", "Ndiaye", "Responsable commercial", "RESPONSABLE_COMMERCIAL", hash);
        compte(EMAIL_FINANCES, "Ibrahima", "Sarr", "Responsable financier", "RESPONSABLE_FINANCES", hash);

        Client alpha = client(CLIENT_ALPHA, "Client essai Alpha", StatutClient.CLIENT, "E2E000000001", maintenant);
        client(CLIENT_PROSPECT, "Prospect essai Bêta", StatutClient.PROSPECT, null, maintenant);
        fournisseur(FOURNISSEUR_CHIMIE, "Fournisseur essai Chimie", "E2E000000101", maintenant);
        fournisseur(FOURNISSEUR_MATERIEL, "Fournisseur essai Matériel", null, maintenant);

        mongoTemplate.insert(ContratClient.builder().id(CONTRAT_BROUILLON)
                .piece(PieceBase.builder().type(TypePiece.CTR).creePar(new AuteurInstantane(null, "Jeu d'essai e2e"))
                        .creeLe(maintenant).build())
                .clientId(alpha.getId()).clientCode(alpha.getCode()).clientRaisonSociale(alpha.getRaisonSociale())
                .sites(new ArrayList<>(List.of(new SiteContrat(E2eReferentielsSeed.SITE_1, "Siège essai", 3))))
                .prestations("Nettoyage des bureaux, cinq jours par semaine")
                .montantMensuelHt(450_000L).dateDebut(aujourdhui.withDayOfMonth(1).plusMonths(1)).dureeMois(12)
                .reconductionTacite(true).preavisJours(30).delaiPaiementJours(30)
                .createdAt(maintenant).updatedAt(maintenant).build());

        LocalDate moisCourant = aujourdhui.withDayOfMonth(1);
        mongoTemplate.insert(CategorieProfessionnelle.builder().id(GRILLE).code(CODE_GRILLE).libelle("Grille essai datée")
                .regimeIpres(RegimeIpres.REGIME_GENERAL)
                .versions(new ArrayList<>(List.of(
                        version(1, moisCourant.minusMonths(12), 150_000L, "Grille d'essai en vigueur"),
                        version(2, moisCourant.plusMonths(1), 165_000L, "Revalorisation d'essai programmée"))))
                .actif(true).version(0L).dateCreation(clock.instant()).dateModification(clock.instant()).build());

        // Cas à trancher, ouverts par les migrations rejouées
        for (String[] c : new String[][]{{"E2E-CH-1", "Hôtel Essai Teranga"}, {"E2E-CH-2", "Hotel Essai Terenga"}}) {
            mongoTemplate.insert(Chantier.builder().id("e2e-chantier-" + c[0].toLowerCase()).reference(c[0])
                    .nom("Chantier d'essai " + c[0]).client(c[1]).dateDebut(aujourdhui).build());
        }
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(E2eArticlesSeed.ARTICLE_MATERIEL)),
                new org.springframework.data.mongodb.core.query.Update().set("fournisseurPrincipal", "Nettoyage Pro Dakar"),
                "articles");
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(E2eArticlesSeed.ARTICLE_A_RECLASSER)),
                new org.springframework.data.mongodb.core.query.Update().set("fournisseurPrincipal", "Nettoyage Pro Dakar SA"),
                "articles");
        mongoTemplate.insert(CategorieProfessionnelle.builder().id(GRILLE_REPRISE).code(CODE_GRILLE_REPRISE)
                .libelle("Grille essai reprise")
                .versions(new ArrayList<>(List.of(version(1, LocalDate.of(2000, 1, 1), 120_000L, "Reprise d'essai"))))
                .paieOrigine(CategorieProfessionnelle.PaieOrigine.builder().numeroIpres("E2E-IPRES-0001")
                        .rib("SN-E2E-RIB-0001").banque("Banque essai").build())
                .actif(true).version(0L).dateCreation(clock.instant()).dateModification(clock.instant()).build());
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", DOSSIER_PAIE)
                .append("matricule", "E2E-P01").append("nom", "Gueye").append("prenom", "Ousseynou")
                .append("poste", "Agent de propreté").append("departement", "Exploitation").append("statut", "ACTIF")
                .append("categorieCode", CODE_GRILLE_REPRISE).append("version", 0L));

        clients.executer(Map.of());
        fournisseurs.executer(Map.of());
        champsPaie.executer(Map.of());
        log.info("Profil e2e : jeu de départ 1f créé (tiers, contrat, grilles, cas à trancher).");
    }

    private void compte(String email, String prenom, String nom, String poste, String codeProfil, String hash) {
        Profil profil = mongoTemplate.findOne(new Query(Criteria.where("code").is(codeProfil)), Profil.class);
        if (profil == null) {
            throw new IllegalStateException("Profil " + codeProfil + " absent (ChangeUnits 0024 et 0054)");
        }
        mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.EXTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, null))
                .prenom(prenom).nom(nom).poste(poste)
                .dateExpiration(LocalDate.now(clock).plusYears(1))
                .motDePasseHash(hash)
                .profilIds(new ArrayList<>(List.of(profil.getId())))
                .perimetre(new Compte.Perimetre()).actif(true).mustChangePassword(false).aRelier(false)
                .creeLe(clock.instant()).build());
    }

    private Client client(String id, String raison, StatutClient statut, String ninea, LocalDateTime maintenant) {
        return mongoTemplate.insert(Client.builder().id(id).code(codes.suivant(CodesTiers.CLIENT)).raisonSociale(raison)
                .raisonSocialeNormalisee(Normalisation.texte(raison)).ninea(ninea).ville("Dakar").statut(statut)
                .actif(true).version(0L).creePar("Jeu d'essai e2e").createdAt(maintenant).updatedAt(maintenant).build());
    }

    private void fournisseur(String id, String raison, String ninea, LocalDateTime maintenant) {
        mongoTemplate.insert(Fournisseur.builder().id(id).code(codes.suivant(CodesTiers.FOURNISSEUR)).raisonSociale(raison)
                .raisonSocialeNormalisee(Normalisation.texte(raison)).ninea(ninea).ville("Dakar")
                .actif(true).version(0L).creePar("Jeu d'essai e2e").createdAt(maintenant).updatedAt(maintenant).build());
    }

    private VersionGrille version(int numero, LocalDate dateEffet, long salaire, String motif) {
        return VersionGrille.builder().numero(numero).dateEffet(dateEffet).salaireBase(salaire)
                .primes(new ArrayList<>()).indemnites(new ArrayList<>()).origine("SAISIE").motif(motif)
                .saisiParNom("Jeu d'essai e2e").saisiLe(clock.instant()).annulee(false).build();
    }
}
