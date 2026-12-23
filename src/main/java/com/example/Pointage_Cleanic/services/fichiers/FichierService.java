package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.Dto.fichiers.FichierDto;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.FichierException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.fichiers.FichierRepository;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier.Action;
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
    public static final int MOTIF_MINIMUM = 10;
    private static final long MO = 1024L * 1024L;

    private final StockageFichiers stockage;
    private final FichierRepository repository;
    private final ControleAccesFichier controle;
    private final ExecuteurTransactionnel executeur;
    private final ParametreService parametres;
    private final CurrentUserProvider currentUser;
    private final CompteRepository comptes;
    private final IdentiteComptes identites;
    private final JournalAcces journal;
    private final Clock clock;

    public FichierService(StockageFichiers stockage, FichierRepository repository, ControleAccesFichier controle,
                          ExecuteurTransactionnel executeur, ParametreService parametres, CurrentUserProvider currentUser,
                          CompteRepository comptes, IdentiteComptes identites, JournalAcces journal, Clock clock) {
        this.stockage = stockage;
        this.repository = repository;
        this.controle = controle;
        this.executeur = executeur;
        this.parametres = parametres;
        this.currentUser = currentUser;
        this.comptes = comptes;
        this.identites = identites;
        this.journal = journal;
        this.clock = clock;
    }

    /** Contenu déposé dans GridFS, en attente de sa métadonnée. */
    public record ContenuPrepare(StockageFichiers.ResultatDepot depot, String nomOriginal, String mimeTypeDeclare) {
    }

    /** Contenu d'un fichier à servir. */
    public record Contenu(Fichier fichier, InputStream flux) {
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
                    return new Contenu(f, stockage.lire(f.getStockageRef()));
                });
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
        return new Contenu(f, stockage.lire(f.getStockageRef()));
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
