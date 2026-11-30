package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.Dto.parametres.VersionParametreDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.exception.ParametreException;
import com.example.Pointage_Cleanic.repositories.parametres.ParametreRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Paramètres datés (lot 1 / 1c, décision D7).
 *
 * <p><b>Lecture à date</b> : {@link #valeurA(String, LocalDate)} renvoie la dernière version non
 * annulée dont la date d'effet est {@code <= date}, sinon la valeur par défaut du catalogue. Un
 * calcul passe toujours une date de référence (date de création de la pièce ; pour le bulletin,
 * sa période), jamais {@code now()} implicite.
 *
 * <p><b>Saisie</b> : une version n'est jamais modifiée. {@link #programmer} écrit une nouvelle
 * version datée d'aujourd'hui au plus tôt (exception de la paie : 1er du mois en cours tant
 * qu'aucun bulletin du mois n'est validé, voir {@link VerrouPeriodePaie}) ; {@link #annuler}
 * annule une version future. Chaque écriture a sa ligne d'audit, dans sa transaction. Une date
 * d'effet passée ne s'écrit que par une migration ({@code migrations.EcrivainParametresMigration}).
 *
 * <p><b>Cache</b> : versions non annulées par clé, en mémoire, invalidées après chaque écriture
 * (après le commit). Valable pour une instance unique, ce qui est le cas en production ; une
 * seconde instance verrait une saisie au plus tard à son redémarrage.
 */
@Service
public class ParametreService {

    static final int MOTIF_MIN = 10;
    static final String OBJET_AUDIT = "PARAMETRE";

    private final ParametreRepository repository;
    private final CatalogueParametres catalogue;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journal;
    private final CurrentUserProvider utilisateur;
    private final Clock clock;
    private final ObjectProvider<VerrouPeriodePaie> verrouPaie;
    private final ObjectMapper mapper;

    private final Map<String, List<Parametre>> cache = new ConcurrentHashMap<>();

    public ParametreService(ParametreRepository repository, CatalogueParametres catalogue,
                            ExecuteurTransactionnel executeur, JournalAudit journal,
                            CurrentUserProvider utilisateur, Clock clock,
                            ObjectProvider<VerrouPeriodePaie> verrouPaie, ObjectMapper mapper) {
        this.repository = repository;
        this.catalogue = catalogue;
        this.executeur = executeur;
        this.journal = journal;
        this.utilisateur = utilisateur;
        this.clock = clock;
        this.verrouPaie = verrouPaie;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------ lecture à date

    /** Valeur en vigueur à {@code date} (catalogue si aucune version). */
    public Object valeurA(String cle, LocalDate date) {
        DefinitionParametre d = catalogue.definition(cle);
        if (date == null) {
            throw new IllegalArgumentException("Date de référence obligatoire pour lire " + cle);
        }
        Parametre v = versionA(cle, date);
        return v != null ? v.getValeur() : d.valeurParDefaut();
    }

    /**
     * Valeur d'une version saisie (ou migrée) en vigueur à {@code date}, <b>sans</b> repli sur le
     * défaut du catalogue : {@code null} si aucune version ne s'applique. Sert quand l'absence de
     * réglage a un sens métier (méthode de valorisation « non définie »).
     */
    public Object valeurSaisieA(String cle, LocalDate date) {
        catalogue.definition(cle);
        Parametre v = versionA(cle, date);
        return v == null ? null : v.getValeur();
    }

    public long entierA(String cle, LocalDate date) {
        return nombre(cle, date).longValue();
    }

    public double decimalA(String cle, LocalDate date) {
        return nombre(cle, date).doubleValue();
    }

    public boolean booleenA(String cle, LocalDate date) {
        return Boolean.TRUE.equals(valeurA(cle, date));
    }

    public Period dureeA(String cle, LocalDate date) {
        Object v = valeurA(cle, date);
        return v == null ? null : Period.parse(v.toString());
    }

    public String texteA(String cle, LocalDate date) {
        Object v = valeurA(cle, date);
        return v == null ? null : v.toString();
    }

    /** Valeur composite convertie (barème, objet) : {@code objetA(cle, date, TrancheIr.class, true)} pour une liste. */
    public <T> T objetA(String cle, LocalDate date, Class<T> type) {
        Object v = valeurA(cle, date);
        return v == null ? null : mapper.convertValue(v, type);
    }

    public <T> List<T> listeA(String cle, LocalDate date, Class<T> element) {
        Object v = valeurA(cle, date);
        if (v == null) {
            return List.of();
        }
        JavaType t = mapper.getTypeFactory().constructCollectionType(List.class, element);
        return mapper.convertValue(v, t);
    }

    /** Valeurs en vigueur à {@code date} de toutes les clés d'un module (écrans du front). */
    public Map<String, Object> valeursDuModule(String module, LocalDate date) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (DefinitionParametre d : catalogue.duModule(module)) {
            m.put(d.cle(), valeurA(d.cle(), date));
        }
        return m;
    }

    /**
     * Prochaine date d'effet programmée strictement après {@code apres}, parmi plusieurs clés (écrans
     * de module : « nouvelle valeur au … »), ou {@code null}.
     */
    public LocalDate prochaineDateEffet(List<String> cles, LocalDate apres) {
        LocalDate prochaine = null;
        for (String cle : cles) {
            catalogue.definition(cle);
            for (Parametre p : versionsActives(cle)) {
                if (p.getDateEffet().isAfter(apres)) {
                    if (prochaine == null || p.getDateEffet().isBefore(prochaine)) {
                        prochaine = p.getDateEffet();
                    }
                    break;
                }
            }
        }
        return prochaine;
    }

    public List<VersionParametreDto> versions(String cle) {
        catalogue.definition(cle);
        List<Parametre> toutes = repository.findByCleOrderByDateEffetAsc(cle);
        LocalDate aujourdhui = aujourdhui();
        Parametre enVigueur = versionA(cle, aujourdhui);
        return toutes.stream().map(p -> versDto(p, enVigueur, aujourdhui)).toList();
    }

    public LocalDate aujourdhui() {
        return LocalDate.now(clock);
    }

    // ------------------------------------------------------------------ saisie

    /** Nouvelle version datée d'une clé (aujourd'hui au plus tôt), avec motif. */
    public VersionParametreDto programmer(String cle, Object valeur, LocalDate dateEffet, String motif) {
        return programmerLot(Map.of(cle, valeur), dateEffet, motif).get(0);
    }

    /**
     * Plusieurs clés à la même date et pour le même motif, dans une seule transaction (écrans de
     * module : barème des congés, escalade…). Tout ou rien.
     *
     * <p>Une clé dont la valeur ne change pas à cette date (même valeur que la version déjà en
     * place) est ignorée : un écran de module renvoie toutes ses valeurs, seules celles qui
     * changent deviennent des versions. Une autre valeur déjà programmée pour la clé à la même
     * date : 409 {@code DOUBLON} (l'annuler d'abord). Rien ne change : 422.
     */
    public List<VersionParametreDto> programmerLot(Map<String, Object> valeurs, LocalDate dateEffet, String motif) {
        if (valeurs == null || valeurs.isEmpty()) {
            throw ParametreException.invalide("Aucune valeur à programmer.");
        }
        String motifNettoye = motifObligatoire(motif);
        List<Parametre> aEcrire = new ArrayList<>();
        for (Map.Entry<String, Object> e : valeurs.entrySet()) {
            DefinitionParametre d = catalogue.definition(e.getKey());
            controlerDateEffet(d, dateEffet);
            Object valeur = ValeursParametres.normaliser(d, e.getValue());
            Parametre enPlace = versionA(d.cle(), dateEffet);
            if (enPlace != null && memeValeur(enPlace.getValeur(), valeur)) {
                continue; // inchangée à cette date
            }
            if (enPlace != null && dateEffet.equals(enPlace.getDateEffet())) {
                throw ParametreException.doublon("Une autre valeur de « " + d.libelle() + " » est déjà programmée au "
                        + dateEffet + " : annulez-la dans « Seuils et listes » ou choisissez une autre date.");
            }
            aEcrire.add(Parametre.builder()
                    .cle(d.cle())
                    .valeur(valeur)
                    .dateEffet(dateEffet)
                    .motif(motifNettoye)
                    .origine(OrigineVersion.SAISIE)
                    .annulee(false)
                    .build());
        }
        if (aEcrire.isEmpty()) {
            throw ParametreException.invalide("Aucune valeur ne change au " + dateEffet + " : rien à programmer.");
        }
        String auteur = utilisateur.currentUserId();
        String auteurNom = utilisateur.currentUserNom();
        LocalDateTime maintenant = LocalDateTime.now(clock);
        List<Parametre> ecrits = executeur.executer(() -> {
            List<Parametre> r = new ArrayList<>();
            for (Parametre p : aEcrire) {
                p.setSaisiPar(auteur);
                p.setSaisiParNom(auteurNom);
                p.setSaisiLe(maintenant);
                Parametre sauve = repository.save(p); // doublon (cle, dateEffet) : 409 DOUBLON
                journal.enregistrer(ActionAudit.PARAMETRE, OBJET_AUDIT, sauve.getId(), sauve.getCle(),
                        null, sauve, motifNettoye);
                r.add(sauve);
            }
            return r;
        });
        ecrits.forEach(p -> invalider(p.getCle()));
        LocalDate aujourdhui = aujourdhui();
        return ecrits.stream()
                .map(p -> versDto(p, versionA(p.getCle(), aujourdhui), aujourdhui))
                .toList();
    }

    /** Annule une version future ; une version atteinte est immuable (409). */
    public VersionParametreDto annuler(String id, String motif) {
        String motifNettoye = motifObligatoire(motif);
        String auteur = utilisateur.currentUserId();
        String auteurNom = utilisateur.currentUserNom();
        Parametre annulee = executeur.executer(() -> {
            Parametre p = repository.findById(id)
                    .orElseThrow(() -> ParametreException.inconnu("Version de paramètre introuvable : " + id));
            if (p.isAnnulee()) {
                throw ParametreException.versionEnVigueur("Cette version est déjà annulée.");
            }
            if (!p.getDateEffet().isAfter(aujourdhui())) {
                throw ParametreException.versionEnVigueur(
                        "Cette version est en vigueur depuis le " + p.getDateEffet()
                                + " : elle ne peut plus être annulée. Programmez une nouvelle valeur.");
            }
            Parametre avant = copie(p);
            p.setAnnulee(true);
            p.setAnnulation(new Parametre.Annulation(auteur, auteurNom, LocalDateTime.now(clock), motifNettoye));
            Parametre sauve = repository.save(p);
            journal.enregistrer(ActionAudit.ANNULATION, OBJET_AUDIT, sauve.getId(), sauve.getCle(),
                    avant, sauve, motifNettoye);
            return sauve;
        });
        invalider(annulee.getCle());
        LocalDate aujourdhui = aujourdhui();
        return versDto(annulee, versionA(annulee.getCle(), aujourdhui), aujourdhui);
    }

    /** Vide le cache d'une clé (appelé aussi par l'écrivain des migrations). */
    public void invalider(String cle) {
        cache.remove(cle);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    cache.remove(cle);
                }
            });
        }
    }

    // ------------------------------------------------------------------ règles

    void controlerDateEffet(DefinitionParametre d, LocalDate dateEffet) {
        if (dateEffet == null) {
            throw ParametreException.invalide("La date d'effet est obligatoire.");
        }
        LocalDate aujourdhui = aujourdhui();
        if (d.premierDuMois()) {
            if (dateEffet.getDayOfMonth() != 1) {
                throw ParametreException.dateEffetPassee(
                        "Un paramètre de paie prend effet le 1er d'un mois (" + d.cle() + ").");
            }
            YearMonth mois = YearMonth.from(dateEffet);
            YearMonth courant = YearMonth.from(aujourdhui);
            if (mois.isBefore(courant)) {
                throw ParametreException.dateEffetPassee(
                        "Date d'effet passée : " + dateEffet + ". Seule une migration écrit une version rétroactive.");
            }
            if (mois.equals(courant) && moisPaieVerrouille(courant)) {
                throw ParametreException.dateEffetPassee(
                        "Le mois " + courant + " a déjà un bulletin validé : le changement prend effet au plus tôt le "
                                + courant.plusMonths(1).atDay(1) + ".");
            }
            return;
        }
        if (dateEffet.isBefore(aujourdhui)) {
            throw ParametreException.dateEffetPassee(
                    "Date d'effet passée : " + dateEffet + ". Une nouvelle valeur prend effet aujourd'hui au plus tôt ; "
                            + "seule une migration écrit une version rétroactive.");
        }
    }

    private boolean moisPaieVerrouille(YearMonth mois) {
        VerrouPeriodePaie verrou = verrouPaie.getIfAvailable();
        return verrou == null || verrou.estVerrouille(mois);
    }

    private static String motifObligatoire(String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MIN) {
            throw ParametreException.invalide("Le motif est obligatoire (au moins " + MOTIF_MIN + " caractères).");
        }
        return m;
    }

    // ------------------------------------------------------------------ interne

    /**
     * Égalité de deux valeurs normalisées ou relues en base : nombres comparés par valeur (un
     * entier relu peut revenir en {@code Integer} ou {@code Long}), listes et objets récursivement.
     */
    static boolean memeValeur(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) {
            return Double.compare(x.doubleValue(), y.doubleValue()) == 0;
        }
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
            return x.size() == y.size() && x.entrySet().stream()
                    .allMatch(e -> y.containsKey(e.getKey()) && memeValeur(e.getValue(), y.get(e.getKey())));
        }
        if (a instanceof List<?> x && b instanceof List<?> y) {
            if (x.size() != y.size()) {
                return false;
            }
            for (int i = 0; i < x.size(); i++) {
                if (!memeValeur(x.get(i), y.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return java.util.Objects.equals(a, b);
    }

    private Parametre versionA(String cle, LocalDate date) {
        Parametre trouvee = null;
        for (Parametre p : versionsActives(cle)) {
            if (p.getDateEffet().isAfter(date)) {
                break;
            }
            trouvee = p;
        }
        return trouvee;
    }

    private List<Parametre> versionsActives(String cle) {
        return cache.computeIfAbsent(cle, c -> repository.findByCleOrderByDateEffetAsc(c).stream()
                .filter(p -> !p.isAnnulee())
                .sorted(Comparator.comparing(Parametre::getDateEffet))
                .toList());
    }

    private Number nombre(String cle, LocalDate date) {
        Object v = valeurA(cle, date);
        if (!(v instanceof Number n)) {
            throw new IllegalStateException("Le paramètre " + cle + " n'a pas de valeur numérique.");
        }
        return n;
    }

    private static VersionParametreDto versDto(Parametre p, Parametre enVigueur, LocalDate aujourdhui) {
        String statut;
        if (p.isAnnulee()) {
            statut = "ANNULEE";
        } else if (p.getDateEffet().isAfter(aujourdhui)) {
            statut = "FUTURE";
        } else if (enVigueur != null && enVigueur.getId() != null && enVigueur.getId().equals(p.getId())) {
            statut = "EN_VIGUEUR";
        } else {
            statut = "PASSEE";
        }
        Parametre.Annulation a = p.getAnnulation();
        return new VersionParametreDto(p.getId(), p.getCle(), p.getValeur(), p.getDateEffet(), p.getSaisiPar(),
                p.getSaisiParNom(), p.getSaisiLe(), p.getMotif(), p.getOrigine(), statut,
                a == null ? null : new VersionParametreDto.AnnulationDto(a.getPar(), a.getParNom(), a.getLe(), a.getMotif()));
    }

    private static Parametre copie(Parametre p) {
        return Parametre.builder().id(p.getId()).cle(p.getCle()).valeur(p.getValeur()).dateEffet(p.getDateEffet())
                .saisiPar(p.getSaisiPar()).saisiParNom(p.getSaisiParNom()).saisiLe(p.getSaisiLe())
                .motif(p.getMotif()).origine(p.getOrigine()).annulee(p.isAnnulee())
                .annulation(p.getAnnulation()).version(p.getVersion()).build();
    }
}
