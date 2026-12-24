package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.Dto.fichiers.FichierDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.FichierException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.migrations.FichiersGridFsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.fichiers.FichierRepository;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier.Action;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.comptes.IdentiteComptes;
import com.example.Pointage_Cleanic.services.comptes.JournalAcces;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Fichiers et pièces jointes (lot 1 / 1i, D12). Un dépôt se fait en deux temps :
 * <ol>
 *   <li>{@link #preparer} : contenu écrit dans GridFS, <b>hors transaction</b>, après contrôle de la
 *       taille (paramètre {@code fichiers.tailleMaxMo} à la date du dépôt) et du type reconnu ;</li>
 *   <li>{@link #enregistrer} : métadonnée {@code fichiers}, <b>dans la transaction</b> de l'appelant,
 *       avec la mise à jour de son propriétaire (place fixe : photo, fiche technique…).</li>
 * </ol>
 * Un dépôt sans métadonnée (transaction en échec) est un orphelin, retiré par le job hebdomadaire.
 * Les routes {@code /api/fichiers} servent les pièces <b>libres</b> (en nombre, catégorie {@code AUTRE}
 * ou pièce de sanction) et la lecture de tout fichier ; les places fixes passent par la route de leur
 * propriétaire.
 */
@Service
public class FichierService {

    public static final String ORIGINE_SAISIE = "SAISIE";
    /** Anciens octets copiés au premier accès à leur place (élément que la 0055 n'a pas repris). */
    public static final String ORIGINE_REPRISE_AU_PREMIER_ACCES = "REPRISE_AU_PREMIER_ACCES";
    public static final int MOTIF_MINIMUM = 10;
    private static final long MO = 1024L * 1024L;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(FichierService.class);

    private final StockageFichiers stockage;
    private final FichierRepository repository;
    private final ControleAccesFichier controle;
    private final ExecuteurTransactionnel executeur;
    private final ParametreService parametres;
    private final CurrentUserProvider currentUser;
    private final CompteRepository comptes;
    private final IdentiteComptes identites;
    private final JournalAcces journal;
    private final RapprochementsEnAttente attente;
    private final JournalAudit audit;
    private final Clock clock;

    public FichierService(StockageFichiers stockage, FichierRepository repository, ControleAccesFichier controle,
                          ExecuteurTransactionnel executeur, ParametreService parametres, CurrentUserProvider currentUser,
                          CompteRepository comptes, IdentiteComptes identites, JournalAcces journal,
                          RapprochementsEnAttente attente, JournalAudit audit, Clock clock) {
        this.stockage = stockage;
        this.repository = repository;
        this.controle = controle;
        this.executeur = executeur;
        this.parametres = parametres;
        this.currentUser = currentUser;
        this.comptes = comptes;
        this.identites = identites;
        this.journal = journal;
        this.attente = attente;
        this.audit = audit;
        this.clock = clock;
    }

    /** Contenu déposé dans GridFS, en attente de sa métadonnée. */
    public record ContenuPrepare(StockageFichiers.ResultatDepot depot, String nomOriginal, String mimeTypeDeclare) {
    }

    /**
     * Contenu d'un fichier à servir : {@code fichier} nul pour des octets d'avant 1i (place fixe pas
     * encore reprise par la 0055).
     */
    public record Contenu(Fichier fichier, InputStream flux, long taille) {
    }

    // ─── Socle, pour les routes des propriétaires (droit déjà vérifié par l'appelant) ─────────────────

    /** Dépose un fichier reçu d'un écran : taille maximale et type admis pour la catégorie. Hors transaction. */
    public ContenuPrepare preparer(MultipartFile fichier, CategorieFichier categorie) {
        if (fichier == null || fichier.isEmpty()) {
            throw FichierException.vide();
        }
        long max = tailleMaxOctets();
        if (fichier.getSize() > max) {
            throw FichierException.tropVolumineux(max);
        }
        StockageFichiers.ResultatDepot depot;
        try (InputStream in = fichier.getInputStream()) {
            depot = stockage.deposer(in, max);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!categorie.admet(depot.mimeType())) {
            // Contenu refusé : le dépôt n'a pas de métadonnée, le job des orphelins le retirera.
            throw FichierException.typeNonAdmis(depot.mimeType(), categorie.name());
        }
        return new ContenuPrepare(depot, nom(fichier.getOriginalFilename()), DetectionType.normaliser(fichier.getContentType()));
    }

    /** Métadonnée du fichier préparé, à appeler <b>dans la transaction</b> qui met à jour le propriétaire. */
    public Fichier enregistrer(ContenuPrepare contenu, TypeProprietaireFichier type, String proprietaireId,
                               CategorieFichier categorie, String emplacement) {
        return repository.save(Fichier.builder()
                .stockageRef(contenu.depot().stockageRef())
                .nomOriginal(contenu.nomOriginal())
                .mimeType(contenu.depot().mimeType())
                .mimeTypeDeclare(contenu.mimeTypeDeclare())
                .taille(contenu.depot().taille())
                .sha256(contenu.depot().sha256())
                .proprietaire(new Fichier.Proprietaire(type, proprietaireId))
                .emplacement(emplacement)
                .categorie(categorie)
                .statut(StatutFichier.ACTIF)
                .creeParCompteId(currentUser.currentUserId())
                .origine(ORIGINE_SAISIE)
                .creeLe(clock.instant())
                .build());
    }

    /**
     * Ancien fichier d'une place fixe remplacé par un nouveau, dans la transaction de l'appelant.
     * Sans effet si l'ancien n'existe pas ou n'est plus actif.
     */
    public void marquerRemplace(String ancienId, String nouveauId) {
        if (ancienId == null) {
            return;
        }
        repository.findById(ancienId).filter(f -> f.getStatut() == StatutFichier.ACTIF).ifPresent(f -> {
            f.setStatut(StatutFichier.REMPLACE);
            f.setRemplacePar(nouveauId);
            repository.save(f);
        });
    }

    /** Fichier d'une place fixe retiré avec un motif, dans la transaction de l'appelant. */
    public void marquerRetire(String fichierId, String motif) {
        if (fichierId == null) {
            return;
        }
        repository.findById(fichierId).filter(f -> f.getStatut() == StatutFichier.ACTIF).ifPresent(f -> retirer(f, motif));
    }

    /** Contenu actif d'une place fixe pour sa route de flux ; vide si le fichier n'est plus servi. */
    public java.util.Optional<Contenu> contenuActif(String fichierId) {
        if (fichierId == null) {
            return java.util.Optional.empty();
        }
        return repository.findById(fichierId)
                .filter(f -> f.getStatut() == StatutFichier.ACTIF)
                .map(f -> {
                    journaliser(f);
                    return new Contenu(f, stockage.lire(f.getStockageRef()), f.getTaille());
                });
    }

    /** Fichier reçu pour une place fixe, déposé hors transaction ; {@code null} si rien n'est envoyé. */
    public ContenuPrepare preparerSiPresent(MultipartFile fichier, CategorieFichier categorie) {
        return fichier == null || fichier.isEmpty() ? null : preparer(fichier, categorie);
    }

    /** Fichier reçu sous forme d'octets (signature en data URL), déposé hors transaction. */
    public ContenuPrepare preparer(byte[] octets, String nomOriginal, String mimeTypeDeclare, CategorieFichier categorie) {
        if (octets == null || octets.length == 0) {
            throw FichierException.vide();
        }
        long max = tailleMaxOctets();
        StockageFichiers.ResultatDepot depot = stockage.deposer(new java.io.ByteArrayInputStream(octets), max);
        if (!categorie.admet(depot.mimeType())) {
            throw FichierException.typeNonAdmis(depot.mimeType(), categorie.name());
        }
        return new ContenuPrepare(depot, nom(nomOriginal), DetectionType.normaliser(mimeTypeDeclare));
    }

    /**
     * Place fixe : métadonnée du nouveau fichier et ancien passé en {@code REMPLACE}, à appeler
     * <b>dans la transaction</b> qui pose {@code fichierId} sur le propriétaire.
     */
    public Fichier poser(ContenuPrepare contenu, TypeProprietaireFichier type, String proprietaireId,
                         CategorieFichier categorie, String emplacement, String ancienId) {
        Fichier f = enregistrer(contenu, type, proprietaireId, categorie, emplacement);
        if (ancienId != null) {
            f.setRemplace(ancienId);
            f = repository.save(f);
            marquerRemplace(ancienId, f.getId());
        }
        return f;
    }

    /** Changement d'une place fixe, préparé hors transaction : nouveau contenu, retrait, ou rien. */
    public record ChangementPlace(ContenuPrepare nouveau, boolean retrait) {
        public static final ChangementPlace AUCUN = new ChangementPlace(null, false);

        public boolean aucun() {
            return nouveau == null && !retrait;
        }
    }

    /**
     * Place fixe après {@link #appliquer} : {@code fichierId} nul après un retrait ; nom et type à
     * recopier sur le propriétaire (ses routes de flux les lisent).
     */
    public record PlaceAppliquee(boolean change, String fichierId, String nomOriginal, String mimeType, long taille) {
    }

    /**
     * Changement demandé par une route de propriétaire (hors transaction) : un fichier envoyé l'emporte
     * sur la demande de retrait.
     */
    public ChangementPlace changement(MultipartFile fichier, boolean retirer, CategorieFichier categorie) {
        ContenuPrepare c = preparerSiPresent(fichier, categorie);
        return c != null ? new ChangementPlace(c, false) : retirer ? new ChangementPlace(null, true) : ChangementPlace.AUCUN;
    }

    /**
     * Applique un changement de place fixe <b>dans la transaction</b> du propriétaire : nouveau fichier
     * (l'ancien passe en {@code REMPLACE}) ou retrait motivé (l'ancien passe en {@code RETIRE}). Les
     * octets d'avant 1i du propriétaire sont alors à vider : leur contenu reste dans le fichier remplacé
     * ou retiré, ou dans la copie faite au premier accès ({@link #preparerReprise},
     * {@link #reprendreEtVider}).
     */
    public PlaceAppliquee appliquer(ChangementPlace changement, String ancienId, TypeProprietaireFichier type,
                                    String proprietaireId, CategorieFichier categorie, String emplacement,
                                    String motifRetrait) {
        if (changement == null || changement.aucun()) {
            return new PlaceAppliquee(false, ancienId, null, null, 0);
        }
        if (changement.retrait()) {
            marquerRetire(ancienId, motifRetrait);
            return new PlaceAppliquee(true, null, null, null, 0);
        }
        Fichier f = poser(changement.nouveau(), type, proprietaireId, categorie, emplacement, ancienId);
        return new PlaceAppliquee(true, f.getId(), f.getNomOriginal(), f.getMimeType(), f.getTaille());
    }

    /**
     * Anciens octets d'une place qu'on remplace ou retire, <b>hors transaction</b> : si aucun fichier du
     * propriétaire n'a leur empreinte (élément que la 0055 n'a pas repris), ils sont déposés dans GridFS,
     * sans contrôle de taille ni de type (Q2 : l'existant est conservé), et l'empreinte du dépôt est
     * vérifiée. {@code null} s'il n'y a rien à copier (vides, déjà gardés, ou même contenu que le
     * nouveau fichier). Un dépôt dont la transaction échoue reste orphelin (job hebdomadaire).
     */
    public ContenuPrepare preparerReprise(byte[] octets, String nomOriginal, String mimeTypeDeclare,
                                          TypeProprietaireFichier type, String proprietaireId,
                                          ChangementPlace changement) {
        if (octets == null || octets.length == 0) {
            return null;
        }
        String empreinte = StockageFichiersGridFs.sha256Hex(octets);
        if (changement != null && changement.nouveau() != null
                && empreinte.equals(changement.nouveau().depot().sha256())) {
            return null;
        }
        if (proprietaireId != null
                && repository.existsByProprietaireTypeAndProprietaireIdAndSha256(type, proprietaireId, empreinte)) {
            return null;
        }
        StockageFichiers.ResultatDepot depot = stockage.deposer(new java.io.ByteArrayInputStream(octets), 0);
        if (!empreinte.equals(depot.sha256())) {
            throw new IllegalStateException("Copie des anciens octets divergente (empreinte du dépôt différente)");
        }
        return new ContenuPrepare(depot, nom(nomOriginal), DetectionType.normaliser(mimeTypeDeclare));
    }

    /**
     * Après {@link #appliquer}, <b>dans la transaction</b> du propriétaire : métadonnée de la copie
     * préparée par {@link #preparerReprise} ({@code REMPLACE} au remplacement, {@code RETIRE} au retrait,
     * rattachée au fichier en place), puis règle de vidage : les anciens octets ne quittent le document
     * que si un fichier de la place (ancien, nouveau ou copie) a une métadonnée et leur empreinte. Sinon
     * ils restent, et le cas est écrit au journal applicatif, sans nom de fichier.
     *
     * <p>Les anciens octets désormais tenus par un fichier (copie de la reprise, ou fichier de même
     * empreinte) : le cas {@code ECHEC_COPIE} ouvert par la migration 0055 pour cette place se ferme
     * ({@code COPIE_REUSSIE}), avec une ligne au journal d'audit.
     *
     * @return {@code true} si les anciens octets peuvent être vidés du document
     */
    public boolean reprendreEtVider(byte[] octets, ContenuPrepare reprise, PlaceAppliquee place, String ancienId,
                                    TypeProprietaireFichier type, String proprietaireId, CategorieFichier categorie,
                                    String emplacement, String motifRetrait) {
        if (octets == null || octets.length == 0) {
            return true;
        }
        String enPlace = place == null ? ancienId : place.fichierId();
        String copie = null;
        if (reprise != null) {
            boolean retrait = enPlace == null || (place != null && place.change() && place.fichierId() == null);
            Fichier f = Fichier.builder()
                    .stockageRef(reprise.depot().stockageRef())
                    .nomOriginal(reprise.nomOriginal())
                    .mimeType(reprise.depot().mimeType())
                    .mimeTypeDeclare(reprise.mimeTypeDeclare())
                    .taille(reprise.depot().taille())
                    .sha256(reprise.depot().sha256())
                    .proprietaire(new Fichier.Proprietaire(type, proprietaireId))
                    .emplacement(emplacement)
                    .categorie(categorie)
                    .statut(retrait ? StatutFichier.RETIRE : StatutFichier.REMPLACE)
                    .remplacePar(retrait ? ancienId : enPlace)
                    .origine(ORIGINE_REPRISE_AU_PREMIER_ACCES)
                    .creeLe(clock.instant())
                    .build();
            if (retrait) {
                f.setMotifRetrait(motifRetrait != null && motifRetrait.trim().length() >= MOTIF_MINIMUM
                        ? motifRetrait.trim() : "Place retirée avant sa reprise");
                f.setRetireParCompteId(currentUser.currentUserId());
                f.setRetireLe(clock.instant());
            }
            copie = repository.save(f).getId();
        }
        String empreinte = StockageFichiersGridFs.sha256Hex(octets);
        boolean garde = Stream.of(ancienId, enPlace, copie).filter(Objects::nonNull).distinct()
                .map(repository::findById).flatMap(java.util.Optional::stream)
                .anyMatch(f -> empreinte.equals(f.getSha256()));
        if (garde) {
            fermerEchecCopie(type, proprietaireId, emplacement, copie != null ? copie : enPlace);
        } else {
            LOG.warn("Fichiers 1i : octets d'avant la reprise conservés, aucun fichier de même empreinte "
                    + "(propriétaire {} {}, place {})", type, proprietaireId, emplacement);
        }
        return garde;
    }

    /** Cas {@code ECHEC_COPIE} de la 0055 pour cette place, fermé dans la transaction du propriétaire. */
    private void fermerEchecCopie(TypeProprietaireFichier type, String proprietaireId, String emplacement, String fichierId) {
        String cle = FichiersGridFsMigration.cleEchec(type, proprietaireId, emplacement);
        Rapprochement ferme = attente.cloreSiOuvert(NatureRapprochement.FICHIER_A_VERIFIER, ControleAccesFichier.collection(type),
                cle, FichiersGridFsMigration.ECHEC_COPIE, Rapprochement.Decision.builder()
                        .action(FichiersGridFsMigration.COPIE_REUSSIE).cibleId(fichierId)
                        .motif("Anciens octets copiés au premier accès").auteurCompteId(currentUser.currentUserId())
                        .le(clock.instant()).build());
        if (ferme != null) {
            audit.enregistrer(ActionAudit.MODIFICATION, "Rapprochement", ferme.getId(), null,
                    Map.of("statut", StatutRapprochement.A_TRAITER.name(), "motif", FichiersGridFsMigration.ECHEC_COPIE),
                    Map.of("statut", StatutRapprochement.TRAITE.name(), "action", FichiersGridFsMigration.COPIE_REUSSIE,
                            "fichierId", String.valueOf(fichierId)),
                    "Copie de la place au premier accès (" + type + ", " + emplacement + ")");
        }
    }

    /** Octets d'un fichier actif, pour un document produit par le serveur (signature d'un PDF). */
    public java.util.Optional<byte[]> octetsActifs(String fichierId) {
        if (fichierId == null) {
            return java.util.Optional.empty();
        }
        return repository.findById(fichierId).filter(f -> f.getStatut() == StatutFichier.ACTIF).map(f -> {
            try (InputStream in = stockage.lire(f.getStockageRef())) {
                return in.readAllBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /**
     * Contenu d'une place fixe pour sa route de flux : le fichier GridFS si {@code fichierId} est posé
     * (vide s'il n'est plus actif, même si les anciens octets restent jusqu'à la phase 2), sinon les
     * octets d'avant 1i. Lecture d'une catégorie sensible inscrite au journal des accès.
     */
    public java.util.Optional<Contenu> place(String fichierId, byte[] octets, TypeProprietaireFichier type,
                                             CategorieFichier categorie) {
        if (fichierId != null) {
            return contenuActif(fichierId);
        }
        if (octets == null || octets.length == 0) {
            return java.util.Optional.empty();
        }
        if (categorie.sensible()) {
            journal.consultationFichier(null, type.name(), categorie.name());
        }
        return java.util.Optional.of(new Contenu(null, new java.io.ByteArrayInputStream(octets), octets.length));
    }

    /** Fichier connu par son identifiant (place fixe d'un propriétaire), sans contrôle de droit. */
    public java.util.Optional<Fichier> parId(String fichierId) {
        return fichierId == null ? java.util.Optional.empty() : repository.findById(fichierId);
    }

    public long tailleMaxOctets() {
        return parametres.entierA(DefinitionsParametres.Fichiers.TAILLE_MAX_MO, LocalDate.now(clock)) * MO;
    }

    // ─── Routes /api/fichiers ────────────────────────────────────────────────────────────────────

    /** Pièce jointe libre déposée sur un propriétaire. */
    public FichierDto deposer(TypeProprietaireFichier type, String proprietaireId, CategorieFichier categorie,
                              MultipartFile fichier) {
        exigerLibre(type, categorie);
        controle.exiger(type, proprietaireId, categorie, Action.DEPOSER);
        ContenuPrepare contenu = preparer(fichier, categorie);
        Fichier f = executeur.executer(() -> enregistrer(contenu, type, proprietaireId, categorie, "pieces"));
        return versDtos(List.of(f)).get(0);
    }

    /** Nouvelle version d'une pièce libre : l'ancienne passe en {@code REMPLACE}. */
    public FichierDto remplacer(String id, MultipartFile fichier) {
        Fichier ancien = actif(id);
        exigerLibre(ancien.getProprietaire().getType(), ancien.getCategorie());
        controle.exiger(ancien.getProprietaire().getType(), ancien.getProprietaire().getId(), ancien.getCategorie(),
                Action.DEPOSER);
        ContenuPrepare contenu = preparer(fichier, ancien.getCategorie());
        Fichier nouveau = executeur.executer(() -> {
            Fichier n = enregistrer(contenu, ancien.getProprietaire().getType(), ancien.getProprietaire().getId(),
                    ancien.getCategorie(), ancien.getEmplacement());
            n.setRemplace(ancien.getId());
            n = repository.save(n);
            Fichier a = actif(id);
            a.setStatut(StatutFichier.REMPLACE);
            a.setRemplacePar(n.getId());
            repository.save(a);
            return n;
        });
        return versDtos(List.of(nouveau)).get(0);
    }

    /** Pièce libre retirée avec un motif (≥ 10 caractères) : plus servie, jamais supprimée. */
    public FichierDto retirer(String id, String motif) {
        String m = motifValide(motif);
        Fichier f = actif(id);
        exigerLibre(f.getProprietaire().getType(), f.getCategorie());
        controle.exiger(f.getProprietaire().getType(), f.getProprietaire().getId(), f.getCategorie(), Action.RETIRER);
        Fichier retire = executeur.executer(() -> retirer(actif(id), m));
        return versDtos(List.of(retire)).get(0);
    }

    /** Fichiers d'un propriétaire que le compte peut lire ; {@code historique} : avec les versions remplacées. */
    public List<FichierDto> lister(TypeProprietaireFichier type, String proprietaireId, boolean historique) {
        Set<CategorieFichier> lisibles = ControleAccesFichier.categories(type).stream()
                .filter(c -> controle.droitSeul(type, c, Action.LIRE))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(CategorieFichier.class)));
        if (lisibles.isEmpty()) {
            throw new org.springframework.security.access.AccessDeniedException("Droit insuffisant sur ces fichiers");
        }
        // Existence, périmètre et règle de santé, sur la première catégorie lisible.
        controle.exiger(type, proprietaireId, lisibles.iterator().next(), Action.LIRE);
        Set<StatutFichier> statuts = historique ? EnumSet.of(StatutFichier.ACTIF, StatutFichier.REMPLACE, StatutFichier.RETIRE)
                : EnumSet.of(StatutFichier.ACTIF);
        List<Fichier> fichiers = repository
                .findByProprietaireTypeAndProprietaireIdAndStatutInOrderByCreeLeDesc(type, proprietaireId, statuts)
                .stream().filter(f -> lisibles.contains(f.getCategorie())).toList();
        return versDtos(fichiers);
    }

    /** Contenu d'un fichier, actif ou remplacé (historique) ; un fichier retiré n'est plus servi. */
    public Contenu lire(String id) {
        Fichier f = repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Fichier introuvable"));
        controle.exiger(f.getProprietaire().getType(), f.getProprietaire().getId(), f.getCategorie(), Action.LIRE);
        if (f.getStatut() != StatutFichier.ACTIF && f.getStatut() != StatutFichier.REMPLACE) {
            throw new ResourceNotFoundException("Fichier retiré");
        }
        journaliser(f);
        return new Contenu(f, stockage.lire(f.getStockageRef()), f.getTaille());
    }

    // ─── Outils ──────────────────────────────────────────────────────────────────────────────────

    private void journaliser(Fichier f) {
        if (f.getCategorie() != null && f.getCategorie().sensible()) {
            journal.consultationFichier(f.getId(), f.getProprietaire().getType().name(), f.getCategorie().name());
        }
    }

    private Fichier retirer(Fichier f, String motif) {
        f.setStatut(StatutFichier.RETIRE);
        f.setMotifRetrait(motif);
        f.setRetireParCompteId(currentUser.currentUserId());
        f.setRetireLe(clock.instant());
        return repository.save(f);
    }

    private Fichier actif(String id) {
        Fichier f = repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Fichier introuvable"));
        if (f.getStatut() != StatutFichier.ACTIF) {
            throw FichierException.inactif();
        }
        return f;
    }

    private static void exigerLibre(TypeProprietaireFichier type, CategorieFichier categorie) {
        if (type == null || categorie == null || !ControleAccesFichier.libre(type, categorie)) {
            throw FichierException.categorieNonAdmise(String.valueOf(categorie), String.valueOf(type)
                    + " (ce fichier se dépose depuis la fiche de son propriétaire)");
        }
    }

    public static String motifValide(String motif) {
        String m = motif == null ? "" : motif.trim();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        return m;
    }

    private static String nom(String original) {
        if (original == null || original.isBlank()) {
            return "fichier";
        }
        String n = original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).strip();
        return n.length() > 200 ? n.substring(0, 200) : n;
    }

    /** DTO d'une liste, noms des auteurs résolus en une requête (comptes) plus une (fiches). */
    private List<FichierDto> versDtos(List<Fichier> fichiers) {
        Set<String> ids = fichiers.stream().flatMap(f -> Stream.of(f.getCreeParCompteId(), f.getRetireParCompteId()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, Compte> parId = ids.isEmpty() ? Map.of() : comptes.findAllById(ids).stream()
                .collect(Collectors.toMap(Compte::getId, Function.identity(), (a, b) -> a));
        Map<String, DossierEmploye> fiches = identites.fiches(parId.values());
        Function<String, String> nom = id -> {
            Compte c = id == null ? null : parId.get(id);
            return c == null ? null : identites.de(c, fiches).nomComplet();
        };
        return fichiers.stream().map(f -> FichierDto.builder()
                .id(f.getId())
                .nomOriginal(f.getNomOriginal())
                .mimeType(f.getMimeType())
                .taille(f.getTaille())
                .categorie(f.getCategorie())
                .statut(f.getStatut())
                .proprietaireType(f.getProprietaire().getType())
                .proprietaireId(f.getProprietaire().getId())
                .creeLe(f.getCreeLe())
                .creeParNom(nom.apply(f.getCreeParCompteId()))
                .remplace(f.getRemplace())
                .remplacePar(f.getRemplacePar())
                .motifRetrait(f.getMotifRetrait())
                .retireLe(f.getRetireLe())
                .retireParNom(nom.apply(f.getRetireParCompteId()))
                .libre(ControleAccesFichier.libre(f.getProprietaire().getType(), f.getCategorie()))
                .url("/api/fichiers/" + f.getId())
                .build()).toList();
    }
}
