package com.example.Pointage_Cleanic.migrations.index;

import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.comptes.CodeUsageUnique;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.JetonRafraichissement;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.evenements.EvenementConsomme;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.parametres.ElementListe;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.pieces.LignePieceRegistre;
import com.example.Pointage_Cleanic.entities.Pointage;
import com.example.Pointage_Cleanic.entities.productionchimie.ControleQualite;
import com.example.Pointage_Cleanic.entities.productionchimie.FicheFormulation;
import com.example.Pointage_Cleanic.entities.productionchimie.FormatConditionnement;
import com.example.Pointage_Cleanic.entities.productionchimie.GrilleControle;
import com.example.Pointage_Cleanic.entities.productionchimie.Lot;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.entities.productionchimie.MouvementStockChimie;
import com.example.Pointage_Cleanic.entities.productionchimie.OrdreFabrication;
import com.example.Pointage_Cleanic.entities.rh.BesoinFormation;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.Contrat;
import com.example.Pointage_Cleanic.entities.rh.DemandeConge;
import com.example.Pointage_Cleanic.entities.rh.DocumentEmploye;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.EvaluationFormation;
import com.example.Pointage_Cleanic.entities.rh.EvaluationPeriodique;
import com.example.Pointage_Cleanic.entities.rh.HeureSupplementaire;
import com.example.Pointage_Cleanic.entities.rh.JourFerie;
import com.example.Pointage_Cleanic.entities.rh.ParticipationFormation;
import com.example.Pointage_Cleanic.entities.rh.RhAbsence;
import com.example.Pointage_Cleanic.entities.rh.Sanction;
import com.example.Pointage_Cleanic.entities.rh.SessionFormation;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.entities.stockv2.BonSortie;
import com.example.Pointage_Cleanic.entities.stockv2.CategorieStock;
import com.example.Pointage_Cleanic.entities.stockv2.Chantier;
import com.example.Pointage_Cleanic.entities.stockv2.HistoriquePointCout;
import com.example.Pointage_Cleanic.entities.stockv2.Inventaire;
import com.example.Pointage_Cleanic.entities.stockv2.MouvementStock;
import com.example.Pointage_Cleanic.entities.stockv2.Plafond;
import com.example.Pointage_Cleanic.entities.stockv2.Magasin;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.stockv2.StockParSite;
import com.example.Pointage_Cleanic.entities.stockv2.SuppressionStockLog;
import com.example.Pointage_Cleanic.entities.terrain.AffectationAgent;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.entities.sms.SmsEnvoye;
import org.bson.Document;

import java.beans.Introspector;
import java.util.ArrayList;
import java.util.List;

/**
 * LA liste des index attendus en base (lot 1 / 1a, décision D3). Seule source : les annotations
 * {@code @Indexed} / {@code @CompoundIndex} ont été retirées des entités (elles n'étaient jamais
 * appliquées, {@code auto-index-creation} étant désactivé) et les classes {@code *IndexesConfig}
 * supprimées. Les index sont créés par les ChangeUnits {@code 0101} à {@code 0105} et
 * {@code IndexesAttendusIT} vérifie que la base contient exactement cette liste.
 *
 * <p>Ajouter un index : une ligne ici, et une <b>nouvelle</b> ChangeUnit (une ChangeUnit
 * appliquée ne repasse pas). Avant un index unique, {@link CreateurIndex} cherche les doublons et
 * échoue s'il en trouve, sans rien dédoublonner.
 *
 * <p>Choix notables (détail : docs/refonte/1a-socle-technique.md §4) :
 * <ul>
 *   <li>Production Chimie et {@code terrain_affectations} : repris <b>à l'identique</b> des
 *       anciennes {@code *IndexesConfig} (noms, clés, sans filtre), déjà présents en production ;</li>
 *   <li>uniques sur un champ facultatif : filtre partiel {@code $type: "string"} au lieu de
 *       {@code sparse} (un champ présent mais {@code null} est indexé par un index sparse) ;</li>
 *   <li>{@code employes_complet.nomComplet} unique : <b>non créé</b> (homonymes légitimes ;
 *       collection legacy à archiver en 1d).</li>
 * </ul>
 */
public final class IndexesAttendus {

    public static final String SOCLE = "socle";
    public static final String RH = "rh";
    public static final String STOCK = "stock";
    public static final String TERRAIN = "terrain";
    public static final String PRODUCTION_CHIMIE = "production-chimie";
    public static final String OUTBOX = "outbox";
    public static final String AUDIT = "audit";
    public static final String REGISTRE = "registre";
    public static final String PARAMETRES = "parametres";
    public static final String LISTES_CHOIX = "listes-choix";
    public static final String COMPTES = "comptes";
    public static final String REFERENTIELS = "referentiels";
    public static final String ARTICLES = "articles";
    public static final String TIERS = "tiers";
    public static final String FICHIERS = "fichiers";
    public static final String NOTIFICATIONS = "notifications";

    private static final List<IndexAttendu> TOUS = construire();

    private IndexesAttendus() {
    }

    public static List<IndexAttendu> tous() {
        return TOUS;
    }

    public static List<IndexAttendu> duModule(String module) {
        return TOUS.stream().filter(i -> i.module().equals(module)).toList();
    }

    private static List<IndexAttendu> construire() {
        List<IndexAttendu> l = new ArrayList<>();

        // ---- Socle : entités partagées et legacy ------------------------------------------
        // employes_complet.agentId_unique / matricule_unique (0101) : collection archivée en 1d (0033),
        // ses index partent avec elle dans archive_employes_complet.
        // produits.search_idx (0101) : ancien catalogue archivé en 1e (0042), l'index part avec lui
        // dans archive_produits.
        l.add(simple(SOCLE, Pointage.class, "date_timestamp_idx", cles("date", 1, "timestamp", -1)));
        l.add(simple(SOCLE, Pointage.class, "search_idx", cles("nom", 1, "prenom", 1, "codeSecret", 1)));
        l.add(simple(SOCLE, Pointage.class, "pointage_flux_idx", cles("codeSecret", 1, "date", 1, "heureDepart", 1)));
        l.add(simple(SOCLE, Pointage.class, "site", cles("site", 1)));
        l.add(simple(SOCLE, Pointage.class, "deviceId", cles("deviceId", 1)));

        // ---- RH ------------------------------------------------------------------------------
        l.add(simple(RH, BesoinFormation.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, BulletinPaie.class, "employe_periode_idx",
                cles("employeId", 1, "periode.annee", 1, "periode.mois", 1)));
        l.add(simple(RH, BulletinPaie.class, "employeId", cles("employeId", 1)));
        l.add(uniqueTexte(RH, CategorieProfessionnelle.class, "code_unique", "code"));
        l.add(simple(RH, Contrat.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, DemandeConge.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, DemandeConge.class, "superieurHierarchiqueId", cles("superieurHierarchiqueId", 1)));
        l.add(simple(RH, DocumentEmploye.class, "employeId", cles("employeId", 1)));
        l.add(uniqueTexte(RH, DossierEmploye.class, "matricule_unique", "matricule"));
        l.add(uniqueTexte(RH, DossierEmploye.class, "agentId_unique", "agentId"));
        l.add(simple(RH, DossierEmploye.class, "email", cles("email", 1)));
        l.add(simple(RH, EvaluationFormation.class, "participationId", cles("participationId", 1)));
        l.add(simple(RH, EvaluationFormation.class, "sessionId", cles("sessionId", 1)));
        l.add(simple(RH, EvaluationPeriodique.class, "employe_periode_idx", cles("employeId", 1, "periode", 1)));
        l.add(simple(RH, EvaluationPeriodique.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, HeureSupplementaire.class, "employeId", cles("employeId", 1)));
        l.add(unique(RH, JourFerie.class, "date_unique", cles("date", 1), null));
        l.add(unique(RH, ParticipationFormation.class, "session_employe_idx", cles("sessionId", 1, "employeId", 1), null));
        l.add(simple(RH, ParticipationFormation.class, "sessionId", cles("sessionId", 1)));
        l.add(simple(RH, ParticipationFormation.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, RhAbsence.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, Sanction.class, "employe_type_dateSanction_idx",
                cles("employeId", 1, "type", 1, "dateSanction", -1)));
        l.add(simple(RH, Sanction.class, "employeId", cles("employeId", 1)));
        l.add(simple(RH, SessionFormation.class, "formationId", cles("formationId", 1)));

        // ---- Stock v2 ------------------------------------------------------------------------
        l.add(uniqueTexte(STOCK, BonEntree.class, "reference_unique", "reference"));
        l.add(uniqueTexte(STOCK, BonSortie.class, "reference_unique", "reference"));
        l.add(simple(STOCK, CategorieStock.class, "parentId", cles("parentId", 1)));
        l.add(uniqueTexte(STOCK, Chantier.class, "reference_unique", "reference"));
        l.add(simple(STOCK, HistoriquePointCout.class, "produitId", cles("produitId", 1)));
        l.add(uniqueTexte(STOCK, Inventaire.class, "reference_unique", "reference"));
        l.add(simple(STOCK, Inventaire.class, "siteId", cles("siteId", 1)));
        l.add(simple(STOCK, Inventaire.class, "statut", cles("statut", 1)));
        l.add(uniqueTexte(STOCK, MouvementStock.class, "reference_unique", "reference"));
        l.add(simple(STOCK, MouvementStock.class, "produitId", cles("produitId", 1)));
        l.add(simple(STOCK, MouvementStock.class, "siteSourceId", cles("siteSourceId", 1)));
        l.add(simple(STOCK, MouvementStock.class, "siteDestinationId", cles("siteDestinationId", 1)));
        l.add(simple(STOCK, MouvementStock.class, "date", cles("date", 1)));
        l.add(simple(STOCK, MouvementStock.class, "bonId", cles("bonId", 1)));
        l.add(simple(STOCK, MouvementStock.class, "inventaireId", cles("inventaireId", 1)));
        l.add(simple(STOCK, MouvementStock.class, "chantierId", cles("chantierId", 1)));
        l.add(simple(STOCK, Plafond.class, "siteId", cles("siteId", 1)));
        l.add(uniqueTexte(STOCK, ProduitStock.class, "code_unique", "code"));
        l.add(simple(STOCK, ProduitStock.class, "categorieId", cles("categorieId", 1)));
        l.add(simple(STOCK, ProduitStock.class, "actif", cles("actif", 1)));
        // Pas de filtre : (produit, entrepôt = null) doit lui aussi être unique.
        l.add(unique(STOCK, StockParSite.class, "produit_site_unique", cles("produitId", 1, "siteId", 1), null));
        l.add(simple(STOCK, SuppressionStockLog.class, "documentId", cles("documentId", 1)));

        // ---- Terrain -------------------------------------------------------------------------
        // Repris à l'identique de l'ancienne TerrainIndexesConfig (déjà en production).
        l.add(simple(TERRAIN, AffectationAgent.class, "statut_debut_fin", cles("statut", 1, "dateDebut", 1, "dateFin", 1)));
        l.add(simple(TERRAIN, AffectationAgent.class, "employe_id", cles("employeId", 1)));
        l.add(simple(TERRAIN, AffectationAgent.class, "site_statut", cles("siteId", 1, "statut", 1)));
        l.add(uniqueTexte(TERRAIN, Materiel.class, "code_unique", "code"));
        l.add(uniqueTexte(TERRAIN, ProduitPhytosanitaire.class, "numeroHomologation_unique", "numeroHomologation"));
        l.add(uniqueTexte(TERRAIN, SiteClient.class, "code_unique", "code"));

        // ---- Production Chimie : à l'identique de l'ancienne ProductionChimieIndexesConfig ----
        // production_chimie_matieres_premieres.code_unique : supprimé par la 0043 (lot 1 / 1e) avant
        // le rattachement aux articles ; le code est lu dans l'article.
        l.add(simple(PRODUCTION_CHIMIE, MatierePremiere.class, "actif", cles("actif", 1)));
        l.add(simple(PRODUCTION_CHIMIE, MouvementStockChimie.class, "matiere_date", cles("matierePremiereId", 1, "date", -1)));
        l.add(simple(PRODUCTION_CHIMIE, MouvementStockChimie.class, "of_id", cles("ordreFabricationId", 1)));
        l.add(simple(PRODUCTION_CHIMIE, MouvementStockChimie.class, "type_date", cles("type", 1, "date", -1)));
        l.add(unique(PRODUCTION_CHIMIE, FicheFormulation.class, "code_unique", cles("code", 1), null));
        l.add(simple(PRODUCTION_CHIMIE, FicheFormulation.class, "statut", cles("statut", 1)));
        l.add(unique(PRODUCTION_CHIMIE, OrdreFabrication.class, "numero_unique", cles("numero", 1), null));
        l.add(simple(PRODUCTION_CHIMIE, OrdreFabrication.class, "statut", cles("statut", 1)));
        l.add(simple(PRODUCTION_CHIMIE, OrdreFabrication.class, "date_lancement", cles("dateLancementPrevue", -1)));
        l.add(simple(PRODUCTION_CHIMIE, OrdreFabrication.class, "operateur", cles("operateurResponsableId", 1)));
        l.add(unique(PRODUCTION_CHIMIE, Lot.class, "numero_unique", cles("numero", 1), null));
        l.add(simple(PRODUCTION_CHIMIE, Lot.class, "produit_date", cles("produitNom", 1, "dateFabrication", -1)));
        l.add(simple(PRODUCTION_CHIMIE, Lot.class, "statut_controle", cles("statutControle", 1)));
        l.add(simple(PRODUCTION_CHIMIE, Lot.class, "statut_stock", cles("statutStock", 1)));
        l.add(simple(PRODUCTION_CHIMIE, Lot.class, "formulation_id", cles("formulationId", 1)));
        l.add(simple(PRODUCTION_CHIMIE, GrilleControle.class, "produit_nom", cles("produitNom", 1)));
        l.add(simple(PRODUCTION_CHIMIE, GrilleControle.class, "formulation_id", cles("formulationId", 1)));
        l.add(simple(PRODUCTION_CHIMIE, ControleQualite.class, "lot_id", cles("lotId", 1)));
        l.add(simple(PRODUCTION_CHIMIE, ControleQualite.class, "produit_date", cles("produitNom", 1, "dateControle", -1)));
        l.add(simple(PRODUCTION_CHIMIE, ControleQualite.class, "decision", cles("decision", 1)));
        l.add(unique(PRODUCTION_CHIMIE, FormatConditionnement.class, "code_unique", cles("code", 1), null));
        l.add(simple(PRODUCTION_CHIMIE, FormatConditionnement.class, "actif", cles("actif", 1)));

        // ---- Outbox des événements de domaine (lot 1 / 1b, D5) : ChangeUnit 0107 --------------
        // Réclamation par le dispatcher : (statut, prochainEssai) et bail expiré (statut, bailJusquA).
        l.add(simple(OUTBOX, EvenementDomaine.class, "statut_prochainEssai", cles("statut", 1, "prochainEssai", 1)));
        l.add(simple(OUTBOX, EvenementDomaine.class, "statut_bail", cles("statut", 1, "bailJusquA", 1)));
        l.add(simple(OUTBOX, EvenementDomaine.class, "agregat", cles("agregatType", 1, "agregatId", 1)));
        l.add(unique(OUTBOX, EvenementConsomme.class, "consommateur_evenement_unique",
                cles("consommateur", 1, "evenementId", 1), null));

        // ---- Journal d'audit (lot 1 / 1b, D6) : ChangeUnit 0108 --------------------------------
        l.add(simple(AUDIT, EntreeAudit.class, "objet_le", cles("objetType", 1, "objetId", 1, "le", -1)));
        l.add(simple(AUDIT, EntreeAudit.class, "compte_le", cles("compteId", 1, "le", -1)));
        l.add(simple(AUDIT, EntreeAudit.class, "le", cles("le", -1)));

        // ---- Registre des pièces (lot 1 / 1b, D4) : ChangeUnit 0109 ----------------------------
        l.add(unique(REGISTRE, LignePieceRegistre.class, "type_piece_unique", cles("type", 1, "pieceId", 1), null));
        l.add(unique(REGISTRE, LignePieceRegistre.class, "type_numero_unique", cles("type", 1, "numero", 1),
                new Document("numero", new Document("$type", "string"))));
        l.add(simple(REGISTRE, LignePieceRegistre.class, "site_statut", cles("siteId", 1, "statut", 1)));

        // ---- Paramètres datés (lot 1 / 1c, D7) : ChangeUnit 0110 -------------------------------
        // Une seule version active par (clé, date d'effet) ; une version annulée libère sa date.
        l.add(unique(PARAMETRES, Parametre.class, "cle_dateEffet_unique", cles("cle", 1, "dateEffet", 1),
                new Document("annulee", false)));

        // ---- Listes de choix (lot 1 / 1c, D7) : ChangeUnit 0111 --------------------------------
        l.add(unique(LISTES_CHOIX, ElementListe.class, "liste_code_unique", cles("liste", 1, "code", 1), null));
        l.add(simple(LISTES_CHOIX, ElementListe.class, "liste_actif_ordre", cles("liste", 1, "actif", 1, "ordre", 1)));

        // ---- Comptes, profils, jetons, journal des accès (lot 1 / 1g, D9, D6) : ChangeUnit 0112 ----
        l.add(uniqueTexte(COMPTES, Compte.class, "email_unique", "identifiants.email"));
        l.add(uniqueTexte(COMPTES, Compte.class, "telephone_unique", "identifiants.telephone"));
        l.add(uniqueTexte(COMPTES, Compte.class, "employeId_unique", "employeId"));
        l.add(uniqueTexte(COMPTES, Compte.class, "appareil_empreinte_unique", "appareil.empreinte"));
        l.add(simple(COMPTES, Compte.class, "actif_type", cles("actif", 1, "type", 1)));
        l.add(simple(COMPTES, Compte.class, "profilIds", cles("profilIds", 1)));
        l.add(uniqueTexte(COMPTES, Profil.class, "code_unique", "code"));
        l.add(unique(COMPTES, JetonRafraichissement.class, "hash_unique", cles("hash", 1), null));
        l.add(simple(COMPTES, JetonRafraichissement.class, "famille", cles("famille", 1)));
        l.add(simple(COMPTES, JetonRafraichissement.class, "compteId_revoque", cles("compteId", 1, "revoque", 1)));
        l.add(ttl(COMPTES, JetonRafraichissement.class, "expireLe_ttl", "expireLe"));
        l.add(ttl(COMPTES, TentativeConnexion.class, "expireLe_ttl", "expireLe"));
        l.add(simple(COMPTES, CodeUsageUnique.class, "compteId_usage", cles("compteId", 1, "usage", 1)));
        l.add(ttl(COMPTES, CodeUsageUnique.class, "expireLe_ttl", "expireLe"));
        l.add(simple(COMPTES, EntreeAcces.class, "compteId_le", cles("compteId", 1, "le", -1)));
        l.add(simple(COMPTES, EntreeAcces.class, "ip_le", cles("ip", 1, "le", -1)));
        l.add(simple(COMPTES, EntreeAcces.class, "le", cles("le", -1)));

        // Lot 1 / 1d : référentiels employé et site (ChangeUnit 0113, après la 0031 qui retire les
        // téléphones en double).
        l.add(uniqueTexte(REFERENTIELS, DossierEmploye.class, "telephone_unique", "telephone"));
        l.add(simple(REFERENTIELS, DossierEmploye.class, "affectations_siteId", cles("affectations.siteId", 1)));
        l.add(simple(REFERENTIELS, DossierEmploye.class, "idsHistoriques", cles("idsHistoriques", 1)));
        l.add(simple(REFERENTIELS, SiteClient.class, "clientId", cles("clientId", 1)));

        // Lot 1 / 1e : référentiel article unique et magasins (ChangeUnit 0114, après les rattachements
        // 0041 à 0046). Au plus une matière première et un produit phyto par article.
        l.add(simple(ARTICLES, ProduitStock.class, "famille_actif", cles("famille", 1, "actif", 1)));
        l.add(simple(ARTICLES, ProduitStock.class, "idsHistoriques", cles("idsHistoriques", 1)));
        l.add(uniqueTexte(ARTICLES, MatierePremiere.class, "articleId_unique", "articleId"));
        l.add(uniqueTexte(ARTICLES, ProduitPhytosanitaire.class, "articleId_unique", "articleId"));
        l.add(simple(ARTICLES, Materiel.class, "articleId", cles("articleId", 1)));
        l.add(uniqueTexte(ARTICLES, Magasin.class, "code_unique", "code"));
        l.add(simple(ARTICLES, Magasin.class, "siteId", cles("siteId", 1)));

        // Lot 1 / 1f : clients, fournisseurs, contrats clients et identifiants de tiers posés par les
        // reprises 0049 et 0050 (ChangeUnit 0115, après elles). La raison sociale normalisée n'est pas
        // unique (une valeur portée par plusieurs fiches est un cas TIERS_AMBIGU).
        for (Class<?> tiers : List.of(Client.class, Fournisseur.class)) {
            l.add(uniqueTexte(TIERS, tiers, "code_unique", "code"));
            l.add(uniqueTexte(TIERS, tiers, "ninea_unique", "ninea"));
            l.add(simple(TIERS, tiers, "raisonSocialeNormalisee", cles("raisonSocialeNormalisee", 1)));
            l.add(simple(TIERS, tiers, "actif", cles("actif", 1)));
        }
        l.add(uniqueTexte(TIERS, ContratClient.class, "numero_unique", "piece.numero"));
        l.add(simple(TIERS, ContratClient.class, "clientId", cles("clientId", 1)));
        l.add(simple(TIERS, ContratClient.class, "sites_siteId", cles("sites.siteId", 1)));
        l.add(simple(TIERS, ContratClient.class, "statut", cles("statut", 1)));
        l.add(simple(TIERS, BonEntree.class, "fournisseurId", cles("fournisseurId", 1)));
        l.add(simple(TIERS, MouvementStockChimie.class, "fournisseurId", cles("fournisseurId", 1)));
        l.add(simple(TIERS, BonSortie.class, "destinataire_clientId", cles("destinataire.clientId", 1)));
        l.add(simple(TIERS, Chantier.class, "clientId", cles("clientId", 1)));

        // 1i (0116) : fichiers d'un propriétaire, empreinte (reprise 0055), référence GridFS (job des orphelins) ;
        // index de GridFS sous leur nom de pilote, créés ici avant le premier dépôt (sinon le pilote les crée seul).
        l.add(simple(FICHIERS, Fichier.class, "proprietaire_statut",
                cles("proprietaire.type", 1, "proprietaire.id", 1, "statut", 1)));
        l.add(simple(FICHIERS, Fichier.class, "sha256", cles("sha256", 1)));
        l.add(simple(FICHIERS, Fichier.class, "stockageRef", cles("stockageRef", 1)));
        l.add(new IndexAttendu(FICHIERS, "fs.files", "filename_1_uploadDate_1", cles("filename", 1, "uploadDate", 1), false, null));
        l.add(new IndexAttendu(FICHIERS, "fs.chunks", "files_id_1_n_1", cles("files_id", 1, "n", 1), true, null));

        // 1k (0117) : cloche d'un compte (non lues d'abord, plus récentes d'abord) ; journal des SMS
        // (limites par compte et par empreinte du numéro, conservation de 30 jours par TTL). L'index
        // unique du téléphone des comptes (telephone_unique) existe depuis 1g et sert au second facteur.
        l.add(simple(NOTIFICATIONS, Notification.class, "destinataire_lue_creeLe",
                cles("destinataireCompteId", 1, "lue", 1, "creeLe", -1)));
        l.add(simple(NOTIFICATIONS, SmsEnvoye.class, "compteId_le", cles("compteId", 1, "le", -1)));
        l.add(simple(NOTIFICATIONS, SmsEnvoye.class, "numeroEmpreinte_le", cles("numeroEmpreinte", 1, "le", -1)));
        l.add(ttl(NOTIFICATIONS, SmsEnvoye.class, "expireLe_ttl", "expireLe"));

        return List.copyOf(l);
    }

    private static IndexAttendu simple(String module, Class<?> entite, String nom, Document cles) {
        return new IndexAttendu(module, collection(entite), nom, cles, false, null);
    }

    private static IndexAttendu unique(String module, Class<?> entite, String nom, Document cles, Document filtre) {
        return new IndexAttendu(module, collection(entite), nom, cles, true, filtre);
    }

    /** Index TTL : le document est effacé par MongoDB à la date portée par le champ. */
    private static IndexAttendu ttl(String module, Class<?> entite, String nom, String champ) {
        return new IndexAttendu(module, collection(entite), nom, cles(champ, 1), false, null, 0L);
    }

    /** Unique sur un champ texte facultatif : seuls les documents où il est une chaîne comptent. */
    private static IndexAttendu uniqueTexte(String module, Class<?> entite, String nom, String champ) {
        return unique(module, entite, nom, cles(champ, 1),
                new Document(champ, new Document("$type", "string")));
    }

    private static Document cles(Object... paires) {
        Document d = new Document();
        for (int i = 0; i < paires.length; i += 2) {
            d.append((String) paires[i], paires[i + 1]);
        }
        return d;
    }

    /** Nom de collection tel que Spring Data le calcule (annotation @Document, sinon nom de classe). */
    static String collection(Class<?> entite) {
        org.springframework.data.mongodb.core.mapping.Document doc =
                entite.getAnnotation(org.springframework.data.mongodb.core.mapping.Document.class);
        if (doc != null && !doc.collection().isBlank()) {
            return doc.collection();
        }
        if (doc != null && !doc.value().isBlank()) {
            return doc.value();
        }
        return Introspector.decapitalize(entite.getSimpleName());
    }
}
