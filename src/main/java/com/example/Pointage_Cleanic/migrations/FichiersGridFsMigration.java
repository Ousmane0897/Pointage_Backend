package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.fichiers.DataUrl;
import com.example.Pointage_Cleanic.services.fichiers.DetectionType;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiers;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiersGridFs;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reprise des fichiers dans GridFS, phase 1 (lot 1 / 1i, D12, conception §3.6), ChangeUnit 0055,
 * <b>non transactionnelle</b> (le contenu se dépose hors transaction), rejouable et reprenable.
 *
 * <p>Pour chacun des 13 emplacements ({@link #EMPLACEMENTS}) : les éléments qui ont des octets et pas
 * encore de {@code fichierId} sont recensés par une agrégation <b>sans les octets</b> (taille, nom,
 * type, date), puis traités <b>par lots bornés en nombre ({@value #NOMBRE_MAX_LOT}) et en volume
 * ({@value #VOLUME_MAX_LOT_MO} Mo cumulés)</b> :
 * <ol>
 *   <li>hors transaction, <b>un élément à la fois</b> : ses seuls octets sont lus (projection), déposés
 *       en flux dans GridFS, l'empreinte du dépôt comparée à celle des octets, puis les octets sont lâchés
 *       avant l'élément suivant. Empreinte divergente : dépôt retiré et réessayé une fois ; au second
 *       échec, l'élément reste sans {@code fichierId} (octets servis comme avant), cas
 *       {@link #ECHEC_COPIE}, et la migration <b>continue</b> (correction du 24/12 : un fichier ne bloque
 *       jamais le démarrage) ;</li>
 *   <li>dans une transaction par lot : métadonnées {@code fichiers} ({@code origine} = {@value #ID},
 *       {@code ACTIF}), {@code fichierId} posé sur chaque élément (seulement s'il n'en a pas), cas à
 *       vérifier.</li>
 * </ol>
 * Les octets ne sont <b>jamais</b> retirés du document (phase 2, plus tard). Un élément qui a déjà un
 * {@code fichierId} est sauté ; une base déjà migrée n'est pas écrite. Interrompue (arrêt du conteneur),
 * la migration n'est pas inscrite au registre Mongock et reprend au démarrage suivant là où elle
 * s'était arrêtée ; les dépôts du lot interrompu, sans métadonnée, sont des orphelins retirés par le job
 * hebdomadaire.
 *
 * <p>Élément qui a déjà un {@code fichierId} mais des octets d'une autre taille que le fichier en place
 * (octets gardés par la règle de vidage de B4) : si aucun fichier du propriétaire n'a leur empreinte,
 * ils sont copiés en {@code REMPLACE}, rattachés au fichier en place ({@code remplacePar}).
 *
 * <p>Aucun rattachement deviné (le propriétaire est le document qui contient les octets). Le contenu
 * est toujours copié et servi ; un doute ouvre un cas {@code FICHIER_A_VERIFIER} non bloquant
 * ({@link #TYPE_INCONNU}, {@link #TYPE_NON_ADMIS}, {@link #TYPE_DIVERGENT}, {@link #TROP_VOLUMINEUX},
 * un motif principal par fichier, dans cet ordre). Décisions de l'écran ou du fichier
 * {@value #ID}{@code .csv} ({@code idSource} = id du fichier, ou
 * {@code TYPE_PROPRIETAIRE:idProprietaire:emplacement}, par exemple {@code INTERVENTION:65a…:photos.0}) :
 * {@code CONSERVER} ou {@code RETIRER} (statut {@code RETIRE}, plus servi ; refusé pour
 * {@code TROP_VOLUMINEUX} seul). Le rapport ({@code migration_rapports}) ne contient que des comptages
 * par emplacement, des motifs et des identifiants : aucun nom de fichier, aucun contenu.
 */
@Slf4j
@Component
public class FichiersGridFsMigration {

    public static final String ID = "0055-fichiers-gridfs";
    public static final String COLLECTION_CAS = Fichier.COLLECTION;

    public static final int NOMBRE_MAX_LOT = 100;
    public static final int VOLUME_MAX_LOT_MO = 50;
    static final long VOLUME_MAX_LOT = VOLUME_MAX_LOT_MO * 1024L * 1024L;
    private static final long MO = 1024L * 1024L;

    public static final String TYPE_INCONNU = "TYPE_INCONNU";
    public static final String TYPE_NON_ADMIS = "TYPE_NON_ADMIS";
    public static final String TYPE_DIVERGENT = "TYPE_DIVERGENT";
    public static final String TROP_VOLUMINEUX = "TROP_VOLUMINEUX";
    /** Empreinte du dépôt divergente deux fois : élément non copié, octets servis comme avant. */
    public static final String ECHEC_COPIE = "ECHEC_COPIE";
    public static final String COPIE_REUSSIE = "COPIE_REUSSIE";
    static final int ESSAIS_DEPOT = 2;
    static final String OBJET_DEPOT_FAUTIF = "depotFichierDivergent";
    static final List<String> MOTIFS = List.of(TYPE_INCONNU, TYPE_NON_ADMIS, TYPE_DIVERGENT, TROP_VOLUMINEUX);

    public static final String CONSERVER = "CONSERVER";
    public static final String RETIRER = "RETIRER";
    public static final Set<String> ACTIONS = Set.of(CONSERVER, RETIRER);
    public static final String DECISION_INVALIDE = "DECISION_INVALIDE";
    static final String DECISION_FICHIER_INCONNU = "DECISION_FICHIER_INCONNU";
    static final String DECISION_SANS_CAS = "DECISION_SANS_CAS";

    /** Forme de l'emplacement dans le document propriétaire. */
    public enum Forme { RACINE, SOUS_DOCUMENT, TABLEAU, DATA_URL }

    /**
     * Emplacement d'avant 1i. {@code conteneur} : sous-document ou tableau ({@code null} à la racine) ;
     * les autres champs sont relatifs au conteneur. {@code champNom}, {@code champType},
     * {@code champDate} : facultatifs.
     */
    public record Emplacement(String code, String collection, TypeProprietaireFichier type, CategorieFichier categorie,
                              Forme forme, String conteneur, String champOctets, String champFichierId,
                              String champNom, String champType, String champDate, String nomParDefaut) {

        String chemin(String champ, int index) {
            return switch (forme) {
                case RACINE -> champ;
                case SOUS_DOCUMENT, DATA_URL -> conteneur + "." + champ;
                case TABLEAU -> conteneur + "." + index + "." + champ;
            };
        }

        /** Valeur de {@code Fichier.emplacement}, la même que celle des routes du propriétaire. */
        String nomEmplacement(int index) {
            return switch (forme) {
                case RACINE -> champOctets;
                case SOUS_DOCUMENT, DATA_URL -> conteneur;
                case TABLEAU -> conteneur + "." + index;
            };
        }
    }

    /** Les 13 emplacements de la conception (§3.6, inventaire de 1i). */
    public static final List<Emplacement> EMPLACEMENTS = List.of(
            new Emplacement("DOSSIER_PHOTO", "dossiers_employes", TypeProprietaireFichier.DOSSIER_EMPLOYE,
                    CategorieFichier.PHOTO, Forme.RACINE, null, "photo", "photoFichierId", null, null, null, "photo"),
            new Emplacement("CONTRAT_FICHIER", "contrats", TypeProprietaireFichier.CONTRAT_RH, CategorieFichier.CONTRAT,
                    Forme.RACINE, null, "fichierContrat", "fichierContratFichierId", "fichierContratNom",
                    "fichierContratMimeType", null, "contrat"),
            new Emplacement("DOCUMENT_RH", "documents_employes", TypeProprietaireFichier.DOCUMENT_EMPLOYE,
                    CategorieFichier.DOCUMENT_RH, Forme.RACINE, null, "fichier", "fichierId", "fichierNom", "typeMime",
                    "dateUpload", "document"),
            new Emplacement("ABSENCE_JUSTIFICATIF", "rh_absences", TypeProprietaireFichier.ABSENCE,
                    CategorieFichier.JUSTIFICATIF, Forme.SOUS_DOCUMENT, "pieceJustificative", "data", "fichierId", "nom",
                    "mimeType", "dateUpload", "justificatif"),
            new Emplacement("SANCTION_PIECE", "sanctions", TypeProprietaireFichier.SANCTION, CategorieFichier.PIECE_SANCTION,
                    Forme.TABLEAU, "piecesJointes", "contenu", "fichierId", "nom", "mimeType", "dateUpload", "piece"),
            new Emplacement("ARTICLE_PHOTO", "articles", TypeProprietaireFichier.ARTICLE, CategorieFichier.PHOTO,
                    Forme.RACINE, null, "photo", "photoFichierId", "photoNom", "photoMimeType", "createdAt", "photo"),
            new Emplacement("ARTICLE_FICHE_TECHNIQUE", "articles", TypeProprietaireFichier.ARTICLE,
                    CategorieFichier.FICHE_TECHNIQUE, Forme.RACINE, null, "ficheTechnique", "ficheTechniqueFichierId",
                    "ficheTechniqueNom", "ficheTechniqueMimeType", "createdAt", "fiche-technique"),
            new Emplacement("MATIERE_PREMIERE_FDS", "production_chimie_matieres_premieres",
                    TypeProprietaireFichier.MATIERE_PREMIERE, CategorieFichier.FDS, Forme.RACINE, null, "ficheSecurite",
                    "ficheSecuriteFichierId", "ficheSecuriteNom", "ficheSecuriteMimeType", "createdAt", "fds"),
            new Emplacement("CONTROLE_CHIMIE_PHOTO", "production_chimie_controles_qualite",
                    TypeProprietaireFichier.CONTROLE_CHIMIE, CategorieFichier.PHOTO, Forme.TABLEAU, "photos", "contenu",
                    "fichierId", "nomFichier", "mimeType", null, "photo"),
            new Emplacement("CONTROLE_TERRAIN_PHOTO", "terrain_controles", TypeProprietaireFichier.CONTROLE_TERRAIN,
                    CategorieFichier.PHOTO, Forme.TABLEAU, "photos", "contenu", "fichierId", "nomFichier", "mimeType",
                    null, "photo"),
            new Emplacement("INTERVENTION_PHOTO", "terrain_interventions", TypeProprietaireFichier.INTERVENTION,
                    CategorieFichier.PHOTO, Forme.TABLEAU, "photos", "contenu", "fichierId", "nomFichier", "mimeType",
                    null, "photo"),
            new Emplacement("INTERVENTION_SIGNATURE", "terrain_interventions", TypeProprietaireFichier.INTERVENTION,
                    CategorieFichier.SIGNATURE, Forme.DATA_URL, "signatureClient", "dataUrl", "fichierId", null, null,
                    null, "signature"),
            new Emplacement("SITE_CAHIER_DES_CHARGES", "sites_clients", TypeProprietaireFichier.SITE_CLIENT,
                    CategorieFichier.CAHIER_DES_CHARGES, Forme.RACINE, null, "cahierDesChargesFichier",
                    "cahierDesChargesFichierId", "cahierDesChargesNomFichier", "cahierDesChargesMimeType", "createdAt",
                    "cahier-des-charges"));

    /**
     * Suivi d'une exécution, pour les tests (mémoire, lots, interruption) ; sans effet en production.
     */
    public interface Observateur {
        /** Octets d'un élément lus ; {@code enMemoire} : éléments dont les octets sont tenus à cet instant. */
        default void octetsLus(int enMemoire, long taille) {
        }

        /** Élément déposé dans GridFS ({@code rang} : depuis le début de l'exécution). */
        default void depose(int rang) {
        }

        /** Résultat d'un dépôt, à l'essai {@code essai} de l'élément {@code element} (tests : dépôt corrompu). */
        default StockageFichiers.ResultatDepot depot(int element, int essai, StockageFichiers.ResultatDepot depot) {
            return depot;
        }

        /** Lot écrit en transaction. */
        default void lotEcrit(int nombre, long octets) {
        }
    }

    private static final Observateur AUCUN = new Observateur() { };

    private final MongoTemplate mongoTemplate;
    private final StockageFichiers stockage;
    private final ExecuteurTransactionnel executeur;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final ParametreService parametres;
    private final GridFsTemplate gridFs;
    private final JournalAudit journal;
    private final Clock clock;

    private volatile Observateur observateur = AUCUN;

    public FichiersGridFsMigration(MongoTemplate mongoTemplate, StockageFichiers stockage,
                                   ExecuteurTransactionnel executeur, RapportMigration rapport,
                                   DecisionsMigration decisions, RapprochementsEnAttente attente,
                                   ParametreService parametres, GridFsTemplate gridFs, JournalAudit journal,
                                   Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.stockage = stockage;
        this.executeur = executeur;
        this.rapport = rapport;
        this.decisions = decisions;
        this.attente = attente;
        this.parametres = parametres;
        this.gridFs = gridFs;
        this.journal = journal;
        this.clock = clock;
    }

    /** Tests : suivi de la prochaine exécution ({@code null} pour le retirer). */
    public void observer(Observateur o) {
        this.observateur = o == null ? AUCUN : o;
    }

    /** Élément recensé, sans ses octets. */
    record Element(Emplacement emplacement, Object parentId, int index, long taille, String fichierId,
                   String nom, String typeDeclare, Instant date) {

        String proprietaireId() {
            return idTexte(parentId);
        }
    }

    /** Élément déposé, en attente de sa métadonnée. */
    private record Depose(Element element, StockageFichiers.ResultatDepot depot, String remplacePar) {
    }

    private static final class Etat {
        final RapportMigration.Contenu contenu = new RapportMigration.Contenu();
        int rang;
        int lots;
        /** Éléments dont les octets sont tenus en mémoire à cet instant (1 au plus). */
        int tenus;
        /** Éléments dont la copie a été tentée. */
        int elements;
        int echecs;
        long octets;
        boolean ecrit;
    }

    public void executer() {
        executer(decisions.chargerActions(ID, ACTIONS));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.DecisionLibre> fichier) {
        Etat etat = new Etat();
        long tailleMax = parametres.entierA(DefinitionsParametres.Fichiers.TAILLE_MAX_MO, LocalDate.now(clock)) * MO;
        for (Emplacement e : EMPLACEMENTS) {
            reprendre(e, tailleMax, etat);
        }
        appliquerDecisions(fichier, etat);
        if (!etat.ecrit && etat.contenu.rejets().isEmpty()) {
            return; // rien à copier ni à décider : base déjà migrée, aucune écriture
        }
        etat.contenu.fixer("lots", etat.lots).fixer("fichiersCopies", etat.rang)
                .fixer("moCopies", (int) Math.ceil(etat.octets / (double) MO)).fixer("echecsCopie", etat.echecs);
        rapport.ecrire(ID, etat.contenu);
        log.info("{} : {} fichiers copiés ({} Mo, {} lots), {} échecs de copie ; cas {}", ID, etat.rang, etat.octets / MO,
                etat.lots, etat.echecs, etat.contenu.parMotif());
    }

    /** Décision prise à l'écran : appliquée par la même règle, sans recopier. */
    public void rejouer() {
        Etat etat = new Etat();
        appliquerDecisions(decisions.chargerActions(ID, ACTIONS), etat);
    }

    // ─── Copie ───────────────────────────────────────────────────────────────────────────────────

    private void reprendre(Emplacement e, long tailleMax, Etat etat) {
        RapportMigration.Contenu c = etat.contenu;
        List<Element> lot = new ArrayList<>();
        long volume = 0;
        List<Element> enPlace = new ArrayList<>();
        for (Element el : recenser(e)) {
            c.compter(RapportMigration.Contenu.cle("lus", e.code()));
            if (el.taille() <= 0) {
                c.compter(RapportMigration.Contenu.cle("vides", e.code()));
                continue;
            }
            if (el.fichierId() != null) {
                enPlace.add(el);
                continue;
            }
            if (!lot.isEmpty() && (lot.size() >= NOMBRE_MAX_LOT || volume + el.taille() > VOLUME_MAX_LOT)) {
                traiterLot(lot, null, tailleMax, etat);
                lot = new ArrayList<>();
                volume = 0;
            }
            lot.add(el);
            volume += el.taille();
        }
        if (!lot.isEmpty()) {
            traiterLot(lot, null, tailleMax, etat);
        }
        reprendreGardes(e, enPlace, tailleMax, etat);
    }

    /**
     * Éléments déjà repris dont les octets n'ont pas la taille du fichier en place : copiés en
     * {@code REMPLACE} si aucun fichier du propriétaire n'a leur empreinte. Les autres sont comptés
     * {@code dejaCopies} sans lire leurs octets (une signature, en texte, est toujours relue).
     */
    private void reprendreGardes(Emplacement e, List<Element> elements, long tailleMax, Etat etat) {
        if (elements.isEmpty()) {
            return;
        }
        Map<String, Fichier> places = new HashMap<>();
        for (int i = 0; i < elements.size(); i += 500) {
            List<String> ids = elements.subList(i, Math.min(elements.size(), i + 500)).stream()
                    .map(Element::fichierId).toList();
            mongoTemplate.find(new Query(Criteria.where("_id").in(ids)), Fichier.class).forEach(f -> places.put(f.getId(), f));
        }
        List<Element> aVerifier = new ArrayList<>();
        for (Element el : elements) {
            Fichier f = places.get(el.fichierId());
            if (f != null && e.forme() != Forme.DATA_URL && f.getTaille() == el.taille()) {
                etat.contenu.compter(RapportMigration.Contenu.cle("dejaCopies", e.code()));
            } else {
                aVerifier.add(el);
            }
        }
        List<Element> lot = new ArrayList<>();
        long volume = 0;
        for (Element el : aVerifier) {
            if (!lot.isEmpty() && (lot.size() >= NOMBRE_MAX_LOT || volume + el.taille() > VOLUME_MAX_LOT)) {
                traiterLot(lot, places, tailleMax, etat);
                lot = new ArrayList<>();
                volume = 0;
            }
            lot.add(el);
            volume += el.taille();
        }
        if (!lot.isEmpty()) {
            traiterLot(lot, places, tailleMax, etat);
        }
    }

    /**
     * Un lot : dépôts un par un hors transaction, puis métadonnées et {@code fichierId} en une
     * transaction. {@code places} non nul : éléments déjà repris (copie en {@code REMPLACE}).
     */
    private void traiterLot(List<Element> lot, Map<String, Fichier> places, long tailleMax, Etat etat) {
        RapportMigration.Contenu c = etat.contenu;
        List<Depose> deposes = new ArrayList<>();
        long octetsLot = 0;
        for (Element el : lot) {
            String code = el.emplacement().code();
            byte[] octets = lireOctets(el);
            if (octets != null) {
                etat.tenus++;
            }
            if (octets == null || octets.length == 0) {
                etat.tenus = octets == null ? etat.tenus : etat.tenus - 1;
                c.compter(RapportMigration.Contenu.cle(el.emplacement().forme() == Forme.DATA_URL ? "illisibles" : "vides", code));
                continue;
            }
            observateur.octetsLus(etat.tenus, octets.length);
            String empreinte = StockageFichiersGridFs.sha256Hex(octets);
            if (places != null && mongoTemplate.exists(new Query(Criteria.where("proprietaire.type").is(el.emplacement().type())
                    .and("proprietaire.id").is(el.proprietaireId()).and("sha256").is(empreinte)), Fichier.class)) {
                c.compter(RapportMigration.Contenu.cle("dejaCopies", code));
                etat.tenus--;
                continue;
            }
            long taille = octets.length;
            etat.elements++;
            StockageFichiers.ResultatDepot depot = null;
            for (int essai = 1; essai <= ESSAIS_DEPOT && depot == null; essai++) {
                StockageFichiers.ResultatDepot d = observateur.depot(etat.elements, essai,
                        stockage.deposer(new ByteArrayInputStream(octets), 0));
                if (empreinte.equals(d.sha256()) && d.taille() == taille) {
                    depot = d;
                } else {
                    retirerDepotFautif(d.stockageRef(), el, essai);
                }
            }
            octets = null; // un seul élément tenu en mémoire
            etat.tenus--;
            if (depot == null) {
                echecCopie(el, etat);
                continue;
            }
            etat.rang++;
            observateur.depose(etat.rang);
            deposes.add(new Depose(el, depot, places == null ? null : el.fichierId()));
            octetsLot += taille;
        }
        if (deposes.isEmpty()) {
            return;
        }
        List<String> motifsParDepot = new ArrayList<>();
        executeur.executer(() -> {
            motifsParDepot.clear();
            for (Depose d : deposes) {
                motifsParDepot.add(ecrire(d, tailleMax));
            }
            return null;
        });
        for (int i = 0; i < deposes.size(); i++) {
            Depose d = deposes.get(i);
            String code = d.element().emplacement().code();
            String motif = motifsParDepot.get(i);
            if (motif == null && d.remplacePar() == null) {
                // Élément modifié pendant la migration (aucune écriture) : dépôt orphelin.
                c.compter(RapportMigration.Contenu.cle("sautes", code));
                continue;
            }
            c.compter(RapportMigration.Contenu.cle(d.remplacePar() == null ? "copies" : "copiesRemplacees", code));
            c.ajouter(RapportMigration.Contenu.cle("ko", code), (int) Math.ceil(d.depot().taille() / 1024.0));
            if (motif != null && !motif.isEmpty()) {
                for (String m : motif.split(",")) {
                    c.compter(RapportMigration.Contenu.cle("motif", m));
                }
            }
        }
        etat.lots++;
        etat.octets += octetsLot;
        etat.ecrit = true;
        observateur.lotEcrit(deposes.size(), octetsLot);
        log.info("{} : lot {} écrit ({} fichiers, {} Ko) ; {} fichiers copiés depuis le début ({} Mo)", ID, etat.lots,
                deposes.size(), octetsLot / 1024, etat.rang, etat.octets / MO);
    }

    /**
     * Dépôt dont l'empreinte ou la taille diffère des octets lus : retiré de GridFS (il n'a pas de
     * métadonnée), retrait tracé au journal d'audit ({@code PURGE}, identifiant seulement).
     */
    private void retirerDepotFautif(String stockageRef, Element el, int essai) {
        log.warn("{} : empreinte du dépôt divergente (emplacement {}, propriétaire {}, essai {}/{}) ; dépôt retiré",
                ID, el.emplacement().code(), el.proprietaireId(), essai, ESSAIS_DEPOT);
        gridFs.delete(new Query(Criteria.where("_id").is(new ObjectId(stockageRef))));
        executeur.executer(() -> journal.enregistrer(ActionAudit.PURGE, OBJET_DEPOT_FAUTIF, stockageRef, null, null, null,
                "Dépôt de la migration " + ID + " à l'empreinte divergente (essai " + essai + ")"));
    }

    /**
     * Copie impossible après {@value #ESSAIS_DEPOT} essais : l'élément reste sans {@code fichierId} (ses
     * octets restent servis par la route de son propriétaire), un cas {@link #ECHEC_COPIE} est ouvert, et
     * la migration continue. Elle se termine normalement et Mongock l'inscrit : <b>rien ne la relance
     * seule</b>. L'élément est repris par une ChangeUnit de rattrapage livrée par l'équipe, qui rappelle
     * {@link #executer()} (les éléments sans {@code fichierId} sont retentés, son cas se ferme), ou, s'il
     * est remplacé ou retiré avant, par la copie des anciens octets de {@code FichierService.preparerReprise}.
     */
    private void echecCopie(Element el, Etat etat) {
        Emplacement e = el.emplacement();
        etat.echecs++;
        etat.ecrit = true;
        etat.contenu.compter(RapportMigration.Contenu.cle("echecs", e.code()));
        etat.contenu.rejeter(new RapportMigration.Rejet(e.collection(), el.proprietaireId(), ECHEC_COPIE, List.of()));
        executeur.executer(() -> attente.signaler(NatureRapprochement.FICHIER_A_VERIFIER, ID, e.collection(),
                cleEchec(el), ECHEC_COPIE, List.of()));
        log.warn("{} : copie impossible (emplacement {}, propriétaire {}) ; octets laissés en place et servis, cas {} ouvert",
                ID, e.code(), el.proprietaireId(), ECHEC_COPIE);
    }

    /** Clé du cas d'un élément non copié : {@code TYPE:idProprietaire:emplacement}. */
    public static String cleEchec(TypeProprietaireFichier type, String proprietaireId, String emplacement) {
        return type.name() + ":" + proprietaireId + ":" + emplacement;
    }

    private static String cleEchec(Element el) {
        return cleEchec(el.emplacement().type(), el.proprietaireId(), el.emplacement().nomEmplacement(el.index()));
    }

    /** Emplacement d'un type de propriétaire désigné par {@code Fichier.emplacement} ({@code photos.2} → photos). */
    public static Emplacement emplacement(TypeProprietaireFichier type, String nomEmplacement) {
        for (Emplacement e : EMPLACEMENTS) {
            if (e.type() == type && (e.nomEmplacement(-1).equals(nomEmplacement)
                    || (e.forme() == Forme.TABLEAU && nomEmplacement.startsWith(e.conteneur() + ".")))) {
                return e;
            }
        }
        return null;
    }

    /**
     * Dans la transaction du lot : {@code fichierId} posé sur l'élément s'il n'en a pas encore, puis sa
     * métadonnée et son cas éventuel. Renvoie les motifs du cas (séparés par des virgules, vide s'il
     * n'y en a pas), ou {@code null} si l'élément n'a pas été repris (il a changé entre-temps).
     */
    private String ecrire(Depose d, long tailleMax) {
        Element el = d.element();
        Emplacement e = el.emplacement();
        StockageFichiers.ResultatDepot depot = d.depot();
        String id = new ObjectId().toHexString();
        if (d.remplacePar() == null) {
            String champ = e.chemin(e.champFichierId(), el.index());
            Criteria filtre = Criteria.where("_id").is(el.parentId()).and(champ).exists(false)
                    .and(e.chemin(e.champOctets(), el.index())).exists(true);
            if (mongoTemplate.updateFirst(new Query(filtre), new Update().set(champ, id), e.collection())
                    .getModifiedCount() == 0) {
                return null;
            }
        }
        List<String> motifs = d.remplacePar() == null ? motifs(e, depot, el.typeDeclare(), tailleMax) : List.of();
        mongoTemplate.insert(Fichier.builder()
                .id(id)
                .stockageRef(depot.stockageRef())
                .nomOriginal(nom(el))
                .mimeType(depot.mimeType())
                .mimeTypeDeclare(el.typeDeclare())
                .taille(depot.taille())
                .sha256(depot.sha256())
                .proprietaire(new Fichier.Proprietaire(e.type(), el.proprietaireId()))
                .emplacement(e.nomEmplacement(el.index()))
                .categorie(e.categorie())
                .statut(d.remplacePar() == null ? StatutFichier.ACTIF : StatutFichier.REMPLACE)
                .remplacePar(d.remplacePar())
                .origine(ID)
                .creeLe(el.date() != null ? el.date() : clock.instant())
                .build());
        if (!motifs.isEmpty()) {
            attente.signaler(NatureRapprochement.FICHIER_A_VERIFIER, ID, COLLECTION_CAS, id, motifs.get(0), List.of());
        }
        if (d.remplacePar() == null) {
            // Copie réussie d'un élément en échec à une exécution précédente (ChangeUnit de rattrapage) : son cas se ferme.
            attente.clore(NatureRapprochement.FICHIER_A_VERIFIER, e.collection(), cleEchec(el), Rapprochement.Decision.builder()
                    .action(COPIE_REUSSIE).cibleId(id).motif("Copie réussie par la migration " + ID).le(clock.instant()).build());
        }
        return String.join(",", motifs);
    }

    /** Motifs de vérification, dans l'ordre de priorité ; le premier est celui du cas. */
    static List<String> motifs(Emplacement e, StockageFichiers.ResultatDepot depot, String typeDeclare, long tailleMax) {
        List<String> m = new ArrayList<>();
        String reconnu = depot.mimeType();
        boolean inconnu = reconnu == null || DetectionType.INCONNU.equals(reconnu);
        if (inconnu) {
            m.add(TYPE_INCONNU);
        } else if (!e.categorie().admet(reconnu)) {
            m.add(TYPE_NON_ADMIS);
        }
        if (!inconnu && typeDeclare != null && !DetectionType.INCONNU.equals(typeDeclare) && !typeDeclare.equals(reconnu)) {
            m.add(TYPE_DIVERGENT);
        }
        if (tailleMax > 0 && depot.taille() > tailleMax) {
            m.add(TROP_VOLUMINEUX);
        }
        return m;
    }

    // ─── Recensement et lecture, sans tenir plus d'un contenu ─────────────────────────────────────

    /** Éléments de l'emplacement qui ont des octets, sans les octets (agrégation, curseur). */
    List<Element> recenser(Emplacement e) {
        List<Element> l = new ArrayList<>();
        List<Document> pipeline = switch (e.forme()) {
            case RACINE, SOUS_DOCUMENT -> List.of(
                    new Document("$match", new Document(e.chemin(e.champOctets(), 0), new Document("$type", "binData"))),
                    new Document("$project", champs(e, e.forme() == Forme.RACINE ? "$" : "$" + e.conteneur() + ".", "$binarySize")));
            case DATA_URL -> List.of(
                    new Document("$match", new Document(e.chemin(e.champOctets(), 0), new Document("$type", "string"))),
                    new Document("$project", champs(e, "$" + e.conteneur() + ".", "$strLenBytes")));
            case TABLEAU -> List.of(
                    new Document("$match", new Document(e.conteneur(), new Document("$type", "array"))
                            .append(e.conteneur() + "." + e.champOctets(), new Document("$type", "binData"))),
                    new Document("$project", new Document("el", new Document("$map", new Document("input",
                            new Document("$range", List.of(0, new Document("$size", "$" + e.conteneur()))))
                            .append("as", "i")
                            .append("in", new Document("$let", new Document("vars", new Document("p",
                                    new Document("$arrayElemAt", List.of("$" + e.conteneur(), "$$i"))))
                                    .append("in", champs(e, "$$p.", "$binarySize").append("i", "$$i"))))))));
        };
        for (Document d : mongoTemplate.getCollection(e.collection()).aggregate(pipeline).allowDiskUse(true).batchSize(500)) {
            if (e.forme() == Forme.TABLEAU) {
                if (d.get("el") instanceof List<?> elements) {
                    for (Object o : elements) {
                        if (o instanceof Document x) {
                            l.add(element(e, d.get("_id"), x, x.getInteger("i", 0)));
                        }
                    }
                }
            } else {
                l.add(element(e, d.get("_id"), d, -1));
            }
        }
        return l;
    }

    /**
     * Projection d'un élément : taille ({@code $binarySize} ou {@code $strLenBytes}, 0 si le champ n'a
     * pas le bon type), {@code fichierId}, nom, type et date. {@code p} : {@code $} à la racine,
     * {@code $conteneur.} dans un sous-document, {@code $$p.} dans un élément de tableau.
     */
    private static Document champs(Emplacement e, String p, String mesure) {
        String octets = p + e.champOctets();
        String attendu = mesure.equals("$strLenBytes") ? "string" : "binData";
        Document d = new Document("t", new Document("$cond", List.of(
                new Document("$eq", List.of(new Document("$type", octets), attendu)),
                new Document(mesure, octets), 0)))
                .append("f", p + e.champFichierId());
        if (e.champNom() != null) {
            d.append("n", p + e.champNom());
        }
        if (e.forme() == Forme.DATA_URL) {
            // Début de la data URL seulement : « data:image/png;base64, », pour le type annoncé.
            d.append("m", new Document("$substrCP", List.of(octets, 0, 64)));
        } else if (e.champType() != null) {
            d.append("m", p + e.champType());
        }
        if (e.champDate() != null) {
            d.append("d", p + e.champDate());
        }
        return d;
    }

    private Element element(Emplacement e, Object parentId, Document x, int index) {
        Number t = x.get("t") instanceof Number n ? n : 0;
        long taille = t.longValue();
        if (e.forme() == Forme.DATA_URL) {
            taille = taille * 3 / 4; // estimation des octets décodés, pour borner le lot
        }
        Object f = x.get("f");
        String fichierId = f instanceof String s && !s.isBlank() ? s : f instanceof ObjectId o ? o.toHexString() : null;
        String nom = x.get("n") instanceof String s && !s.isBlank() ? s : null;
        String type = !(x.get("m") instanceof String s) ? null
                : DetectionType.normaliser(e.forme() == Forme.DATA_URL ? DataUrl.type(s) : s);
        Instant date = x.get("d") instanceof Date d ? d.toInstant()
                : parentId instanceof ObjectId o ? o.getDate().toInstant() : null;
        return new Element(e, parentId, index, taille, fichierId, nom, type, date);
    }

    /** Octets du seul élément, par projection (ou agrégation pour un tableau). */
    private byte[] lireOctets(Element el) {
        Emplacement e = el.emplacement();
        Object valeur;
        if (e.forme() == Forme.TABLEAU) {
            Document d = mongoTemplate.getCollection(e.collection()).aggregate(List.of(
                    new Document("$match", new Document("_id", el.parentId())),
                    new Document("$project", new Document("_id", 0).append("c", new Document("$let", new Document("vars",
                            new Document("p", new Document("$arrayElemAt", List.of("$" + e.conteneur(), el.index()))))
                            .append("in", "$$p." + e.champOctets())))))).first();
            valeur = d == null ? null : d.get("c");
        } else {
            String chemin = e.chemin(e.champOctets(), el.index());
            Document d = mongoTemplate.getCollection(e.collection()).find(new Document("_id", el.parentId()))
                    .projection(new Document(chemin, 1)).first();
            valeur = d == null ? null : valeurA(d, chemin);
        }
        if (e.forme() == Forme.DATA_URL) {
            return valeur instanceof String s ? DataUrl.decoder(s) : null;
        }
        return valeur instanceof Binary b ? b.getData() : valeur instanceof byte[] o ? o : null;
    }

    private static Object valeurA(Document d, String chemin) {
        Object v = d;
        for (String partie : chemin.split("\\.")) {
            if (!(v instanceof Document doc)) {
                return null;
            }
            v = doc.get(partie);
        }
        return v;
    }

    private static String nom(Element el) {
        String n = el.nom();
        if (n == null) {
            return el.emplacement().nomParDefaut();
        }
        n = n.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).strip();
        if (n.isEmpty()) {
            return el.emplacement().nomParDefaut();
        }
        return n.length() > 200 ? n.substring(0, 200) : n;
    }

    // ─── Décisions ───────────────────────────────────────────────────────────────────────────────

    /** Une décision à appliquer, venue du fichier ou de l'écran. */
    private record Choix(String action, String motif, String auteurCompteId, boolean fichier) {
    }

    private void appliquerDecisions(Map<String, DecisionsMigration.DecisionLibre> fichier, Etat etat) {
        RapportMigration.Contenu c = etat.contenu;
        Map<String, Choix> parFichier = new HashMap<>();
        for (DecisionsMigration.DecisionLibre d : fichier.values()) {
            Fichier f = resoudre(d.idSource());
            if (f == null) {
                c.rejeter(new RapportMigration.Rejet(COLLECTION_CAS, d.idSource(), DECISION_FICHIER_INCONNU, List.of()));
                continue;
            }
            parFichier.put(f.getId(), new Choix(d.action(), "Fichier de décisions " + ID + " (" + d.auteur() + ", "
                    + d.date() + ")", null, true));
        }
        // Décisions de l'écran dont l'effet n'est pas encore appliqué (fichier retiré toujours actif).
        for (Rapprochement r : mongoTemplate.find(new Query(Criteria.where("nature").is(NatureRapprochement.FICHIER_A_VERIFIER)
                .and("statut").is(StatutRapprochement.TRAITE).and("decision.action").is(RETIRER)), Rapprochement.class)) {
            parFichier.putIfAbsent(r.getObjetId(), new Choix(RETIRER, r.getDecision().getMotif(),
                    r.getDecision().getAuteurCompteId(), false));
        }
        if (parFichier.isEmpty()) {
            return;
        }
        executeur.executer(() -> {
            for (Map.Entry<String, Choix> e : parFichier.entrySet()) {
                appliquer(e.getKey(), e.getValue(), c, etat);
            }
            return null;
        });
    }

    private void appliquer(String fichierId, Choix choix, RapportMigration.Contenu c, Etat etat) {
        Fichier f = mongoTemplate.findById(fichierId, Fichier.class);
        Rapprochement cas = mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.FICHIER_A_VERIFIER)
                .and("collectionObjet").is(COLLECTION_CAS).and("objetId").is(fichierId)), Rapprochement.class);
        if (cas == null) {
            if (choix.fichier()) {
                c.rejeter(new RapportMigration.Rejet(COLLECTION_CAS, fichierId, DECISION_SANS_CAS, List.of()));
            }
            return;
        }
        if (choix.fichier() && cas.getStatut() == StatutRapprochement.TRAITE) {
            if (!RETIRER.equals(cas.getDecision() == null ? null : cas.getDecision().getAction())) {
                return; // déjà tranché à l'écran : le fichier ne rouvre rien
            }
            choix = new Choix(RETIRER, cas.getDecision().getMotif(), cas.getDecision().getAuteurCompteId(), false);
        }
        String refus = refus(cas.getMotif(), choix.action());
        if (refus != null) {
            c.rejeter(new RapportMigration.Rejet(COLLECTION_CAS, fichierId, refus, List.of()));
            attente.signaler(NatureRapprochement.FICHIER_A_VERIFIER, ID, COLLECTION_CAS, fichierId, cas.getMotif(), List.of());
            return;
        }
        if (RETIRER.equals(choix.action()) && f != null && f.getStatut() == StatutFichier.ACTIF) {
            mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(new ObjectId(fichierId)).and("statut").is(StatutFichier.ACTIF)),
                    new Update().set("statut", StatutFichier.RETIRE).set("motifRetrait", choix.motif())
                            .set("retireParCompteId", choix.auteurCompteId()).set("retireLe", clock.instant())
                            .inc("version", 1), Fichier.class);
            c.compter("fichiersRetires");
            etat.ecrit = true;
        }
        if (choix.fichier()) {
            attente.clore(NatureRapprochement.FICHIER_A_VERIFIER, COLLECTION_CAS, fichierId, Rapprochement.Decision.builder()
                    .action(choix.action()).motif(choix.motif()).le(clock.instant()).build());
            c.compter(RapportMigration.Contenu.cle("decides", choix.action()));
            etat.ecrit = true;
        }
    }

    /**
     * Motif du refus d'une décision, ou {@code null} si elle s'applique. Seule règle, aussi appelée par
     * l'écran : {@code RETIRER} est refusé pour un fichier seulement trop volumineux (il reste lisible).
     */
    public static String refus(String motifDuCas, String action) {
        if (!ACTIONS.contains(action)) {
            return DECISION_INVALIDE;
        }
        return RETIRER.equals(action) && TROP_VOLUMINEUX.equals(motifDuCas) ? DECISION_INVALIDE : null;
    }

    /** Actions possibles pour un cas de ce motif. */
    public static List<String> actions(String motifDuCas) {
        return TROP_VOLUMINEUX.equals(motifDuCas) ? List.of(CONSERVER) : List.of(CONSERVER, RETIRER);
    }

    /** Fichier désigné par son id ou par {@code TYPE:idProprietaire:emplacement} (copie de la 0055). */
    private Fichier resoudre(String idSource) {
        if (ObjectId.isValid(idSource)) {
            Fichier f = mongoTemplate.findById(idSource, Fichier.class);
            if (f != null) {
                return f;
            }
        }
        String[] p = idSource.split(":", 3);
        if (p.length != 3) {
            return null;
        }
        TypeProprietaireFichier type;
        try {
            type = TypeProprietaireFichier.valueOf(p[0].strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
        return mongoTemplate.findOne(new Query(Criteria.where("proprietaire.type").is(type)
                .and("proprietaire.id").is(p[1].strip()).and("emplacement").is(p[2].strip().replace(':', '.'))
                .and("origine").is(ID)), Fichier.class);
    }

    public static String idTexte(Object id) {
        return id instanceof ObjectId o ? o.toHexString() : Objects.toString(id);
    }
}
