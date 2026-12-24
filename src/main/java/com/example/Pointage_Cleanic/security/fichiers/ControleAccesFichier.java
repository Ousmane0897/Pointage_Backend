package com.example.Pointage_Cleanic.security.fichiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.FichierException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.security.FiltrePerimetre;
import com.example.Pointage_Cleanic.services.rh.CongeIdentiteService;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.AUTRE;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.CAHIER_DES_CHARGES;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.CONTRAT;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.DOCUMENT_RH;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.FDS;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.FICHE_TECHNIQUE;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.JUSTIFICATIF;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.PHOTO;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.PIECE_SANCTION;
import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.SIGNATURE;

/**
 * Droit sur un fichier, déduit de son propriétaire (lot 1 / 1i, D12, registre {@code ControleAccesFichier}).
 * Pour chaque type de propriétaire : sous-rubriques qui ouvrent la lecture (comme la route de flux
 * d'avant 1i, oracle {@code ControleAccesFichierMigrationIT}), sous-rubrique d'écriture (SAISIE),
 * catégories admises et catégories <b>libres</b> (pièces jointes en nombre, déposées et retirées par
 * {@code /api/fichiers} ; les autres ont une place fixe sur leur propriétaire et passent par sa route).
 *
 * <p>En plus du droit : le <b>périmètre</b> (sites et employés, écart admis le 22/12, absent des routes
 * d'avant), et pour le justificatif d'absence, la règle de sa route d'avant 1i, sans rien ouvrir de plus
 * (correction du 24/12) : le <b>périmètre des congés</b> ({@code CongeIdentiteService.perimetreLecture} :
 * RH des congés ou Direction pour tous, sinon soi-même et ses subordonnés), pour toute action, puis la
 * règle fixe <b>SANTE</b> en lecture ({@code rh.absences} ou la personne concernée).
 * Les pièces des sanctions sont réservées à la RH et à la Direction ({@code rh.sanctions}, CDC §5.10).
 */
@Component
public class ControleAccesFichier {

    public enum Action { LIRE, DEPOSER, RETIRER }

    private static final String[] REFERENTIEL = {"rh.*", "terrain.*", "stock.*", "productionChimie.*", "dashboard"};

    private enum Perimetre { AUCUN, EMPLOYE, EMPLOYE_PAR_CHAMP, SITE, SITE_PAR_CHAMP }

    private record Regle(String collection, String[] lecture, Map<CategorieFichier, String[]> lectureParCategorie,
                         String ecriture, Set<CategorieFichier> categories, Set<CategorieFichier> libres,
                         Perimetre perimetre, boolean sante) {

        /** Justificatif d'absence : périmètre des congés de la route d'avant 1i, en plus du reste. */
        boolean perimetreConges() {
            return sante;
        }
    }

    private static final Map<TypeProprietaireFichier, Regle> REGLES = new EnumMap<>(TypeProprietaireFichier.class);

    static {
        REGLES.put(TypeProprietaireFichier.DOSSIER_EMPLOYE, new Regle("dossiers_employes", REFERENTIEL,
                Map.of(AUTRE, new String[]{"rh.dossierEmploye"}), "rh.dossierEmploye",
                Set.of(PHOTO, AUTRE), Set.of(AUTRE), Perimetre.EMPLOYE, false));
        REGLES.put(TypeProprietaireFichier.CONTRAT_RH, new Regle("contrats", new String[]{"rh.contrats", "rh.dossierEmploye"},
                Map.of(), "rh.contrats", Set.of(CONTRAT), Set.of(), Perimetre.EMPLOYE_PAR_CHAMP, false));
        REGLES.put(TypeProprietaireFichier.DOCUMENT_EMPLOYE, new Regle("documents_employes",
                new String[]{"rh.documents", "rh.dossierEmploye"}, Map.of(), "rh.documents", Set.of(DOCUMENT_RH), Set.of(),
                Perimetre.EMPLOYE_PAR_CHAMP, false));
        REGLES.put(TypeProprietaireFichier.ABSENCE, new Regle("rh_absences",
                new String[]{"rh.absences", "rh.conges", "rh.dossierEmploye"}, Map.of(), "rh.absences", Set.of(JUSTIFICATIF),
                Set.of(), Perimetre.EMPLOYE_PAR_CHAMP, true));
        REGLES.put(TypeProprietaireFichier.SANCTION, new Regle("sanctions", new String[]{"rh.sanctions"}, Map.of(),
                "rh.sanctions", Set.of(PIECE_SANCTION), Set.of(PIECE_SANCTION), Perimetre.EMPLOYE_PAR_CHAMP, false));
        REGLES.put(TypeProprietaireFichier.ARTICLE, new Regle("articles", new String[]{"stock.*"}, Map.of(), "stock.catalogue",
                Set.of(PHOTO, FICHE_TECHNIQUE, AUTRE), Set.of(AUTRE), Perimetre.AUCUN, false));
        REGLES.put(TypeProprietaireFichier.MATIERE_PREMIERE, new Regle("production_chimie_matieres_premieres",
                new String[]{"productionChimie.*"}, Map.of(), "productionChimie.matieresPremieres", Set.of(FDS), Set.of(),
                Perimetre.AUCUN, false));
        REGLES.put(TypeProprietaireFichier.CONTROLE_CHIMIE, new Regle("production_chimie_controles_qualite",
                new String[]{"productionChimie.*"}, Map.of(), "productionChimie.controleQualite", Set.of(PHOTO), Set.of(),
                Perimetre.AUCUN, false));
        REGLES.put(TypeProprietaireFichier.CONTROLE_TERRAIN, new Regle("terrain_controles", new String[]{"terrain.*"},
                Map.of(), "terrain.controleQualite", Set.of(PHOTO), Set.of(), Perimetre.SITE_PAR_CHAMP, false));
        REGLES.put(TypeProprietaireFichier.INTERVENTION, new Regle("terrain_interventions", new String[]{"terrain.*"},
                Map.of(), "terrain.interventions", Set.of(PHOTO, SIGNATURE), Set.of(), Perimetre.SITE_PAR_CHAMP, false));
        REGLES.put(TypeProprietaireFichier.SITE_CLIENT, new Regle("sites_clients", REFERENTIEL, Map.of(),
                "terrain.sitesClients", Set.of(CAHIER_DES_CHARGES), Set.of(), Perimetre.SITE, false));
    }

    private final Droits droits;
    private final FiltrePerimetre perimetre;
    private final MongoTemplate mongoTemplate;
    private final CurrentUserProvider currentUserProvider;
    private final CongeIdentiteService congeIdentite;

    public ControleAccesFichier(Droits droits, FiltrePerimetre perimetre, MongoTemplate mongoTemplate,
                                CurrentUserProvider currentUserProvider, CongeIdentiteService congeIdentite) {
        this.droits = droits;
        this.perimetre = perimetre;
        this.mongoTemplate = mongoTemplate;
        this.currentUserProvider = currentUserProvider;
        this.congeIdentite = congeIdentite;
    }

    /** Catégories admises pour ce propriétaire. */
    public static Set<CategorieFichier> categories(TypeProprietaireFichier type) {
        return REGLES.get(type).categories();
    }

    /** Catégorie libre : pièces jointes en nombre, déposées et retirées par {@code /api/fichiers}. */
    public static boolean libre(TypeProprietaireFichier type, CategorieFichier categorie) {
        return REGLES.get(type).libres().contains(categorie);
    }

    /** Collection du propriétaire. */
    public static String collection(TypeProprietaireFichier type) {
        return REGLES.get(type).collection();
    }

    /**
     * Décision du droit seul, sans propriétaire chargé (oracle des comptes migrés) : sous-rubriques
     * et niveau, sans périmètre ni règle SANTE.
     */
    public boolean droitSeul(TypeProprietaireFichier type, CategorieFichier categorie, Action action) {
        Regle r = REGLES.get(type);
        if (action == Action.LIRE) {
            String[] cles = r.lectureParCategorie().getOrDefault(categorie, r.lecture());
            for (String cle : cles) {
                if (droits.peut(cle, NiveauDroit.LECTURE)) {
                    return true;
                }
            }
            return false;
        }
        return droits.peut(r.ecriture(), NiveauDroit.SAISIE);
    }

    /**
     * Exige le droit sur un fichier de ce propriétaire : 404 si le propriétaire n'existe pas ou sort du
     * périmètre (comme les listes, qui ne le montrent pas), 403 sans le droit ou, pour un justificatif,
     * sans le droit de voir la santé.
     */
    public void exiger(TypeProprietaireFichier type, String proprietaireId, CategorieFichier categorie, Action action) {
        Regle r = REGLES.get(type);
        if (categorie != null && !r.categories().contains(categorie)) {
            throw FichierException.categorieNonAdmise(categorie.name(), type.name());
        }
        Document proprietaire = charger(r.collection(), proprietaireId);
        if (proprietaire == null || !dansPerimetre(r, proprietaire)) {
            throw new ResourceNotFoundException("Propriétaire du fichier introuvable");
        }
        if (!droitSeul(type, categorie, action)) {
            throw new AccessDeniedException("Droit insuffisant sur ce fichier");
        }
        if (r.perimetreConges() && !dansPerimetreConges(proprietaire)) {
            throw new AccessDeniedException("Absence hors de votre périmètre (règle des congés et absences)");
        }
        if (r.sante() && action == Action.LIRE && !voitLaSante(proprietaire)) {
            throw new AccessDeniedException("Donnée de santé : réservée à la RH et à la personne concernée");
        }
    }

    /**
     * Décision sur un fichier à vérifier de la reprise 0055 (écran « Fichiers à vérifier », lot 1 / 1i,
     * Q4) : VALIDATION sur la sous-rubrique d'écriture du propriétaire, sans regarder le propriétaire.
     */
    public boolean peutDecider(TypeProprietaireFichier type) {
        return droits.peut(REGLES.get(type).ecriture(), NiveauDroit.VALIDATION);
    }

    /**
     * Exige le droit de trancher un fichier à vérifier : celui de le lire (404 hors périmètre, 403 sans
     * le droit ou sans la santé pour un justificatif), puis VALIDATION sur le module du propriétaire (403).
     */
    public void exigerDecision(TypeProprietaireFichier type, String proprietaireId, CategorieFichier categorie) {
        exiger(type, proprietaireId, categorie, Action.LIRE);
        if (!peutDecider(type)) {
            throw new AccessDeniedException("Décision réservée au niveau VALIDATION sur le module du propriétaire");
        }
    }

    /** Même règle que la route d'avant 1i ({@code RhAbsenceService.requireById}). */
    private boolean dansPerimetreConges(Document proprietaire) {
        Object employe = proprietaire.get("employeId");
        return congeIdentite.perimetreLecture().voitEmploye(employe == null ? null : employe.toString());
    }

    private boolean voitLaSante(Document proprietaire) {
        if (droits.peut("rh.absences", NiveauDroit.LECTURE)) {
            return true;
        }
        Object employe = proprietaire.get("employeId");
        return employe != null && currentUserProvider.employeIdCourant().map(employe.toString()::equals).orElse(false);
    }

    private boolean dansPerimetre(Regle r, Document proprietaire) {
        if (!perimetre.restreint()) {
            return true;
        }
        return switch (r.perimetre()) {
            case AUCUN -> true;
            case SITE -> perimetre.siteVisible(idTexte(proprietaire.get("_id")));
            case SITE_PAR_CHAMP -> {
                Object site = proprietaire.get("siteId");
                yield site != null && perimetre.siteVisible(site.toString());
            }
            case EMPLOYE -> perimetre.employeVisible(mongoTemplate.getConverter().read(DossierEmploye.class, proprietaire));
            case EMPLOYE_PAR_CHAMP -> {
                Object employe = proprietaire.get("employeId");
                Document dossier = employe == null ? null : charger("dossiers_employes", employe.toString());
                yield dossier != null && perimetre.employeVisible(mongoTemplate.getConverter().read(DossierEmploye.class, dossier));
            }
        };
    }

    /** Propriétaire par identifiant, qu'il soit enregistré en {@code ObjectId} ou en texte ; sans les octets. */
    private Document charger(String collection, String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        List<Object> ids = new ArrayList<>();
        ids.add(id);
        if (ObjectId.isValid(id)) {
            ids.add(new ObjectId(id));
        }
        Query q = new Query(Criteria.where("_id").in(ids));
        q.fields().include("_id", "employeId", "siteId", "affectations");
        return mongoTemplate.findOne(q, Document.class, collection);
    }

    private static String idTexte(Object id) {
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }
}
