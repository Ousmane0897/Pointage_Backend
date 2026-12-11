package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementFicheRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementFicheRequest.Action;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementFicheDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.GardeFouComptesException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.migrations.DossiersNormalisationMigration;
import com.example.Pointage_Cleanic.migrations.EmployesLegacyMigration;
import com.example.Pointage_Cleanic.migrations.SitesAffectationsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Panneau « Cas à trancher » de la Gestion du personnel (lot 1 / 1d, écart 6) : cas des fiches
 * laissés par les migrations 0030 (libellé de site), 0031 (doublon probable) et 0032 (fiche legacy).
 * Lecture avec {@code rh.dossierEmploye} en LECTURE, décision en VALIDATION.
 *
 * <p>La décision est enregistrée sur le cas, puis appliquée en rejouant la migration concernée, qui
 * relit les décisions de l'écran : une seule règle d'application, celle qui a été testée. Le tout
 * dans une transaction ({@link ExecuteurTransactionnel}), tracé au journal d'audit.
 *
 * <p>Garde-fous (consigne du 10/12, comme pour les comptes) :
 * <ul>
 *   <li>une décision qui touche la fiche de l'auteur : 403 {@code AUTO_MODIFICATION} ;</li>
 *   <li>une décision qui touche une fiche reliée à un compte DIRECTION ou ADMIN : réservée à un
 *       compte DIRECTION (403 {@code RESERVE_DIRECTION}).</li>
 * </ul>
 * Fiches touchées : la fiche cible d'un lien legacy ; toutes les fiches d'un doublon ; les fiches
 * qui portent le libellé de site. {@code CREER} et {@code IGNORER} d'une fiche legacy n'en touchent
 * aucune. Aucune fusion de fiches, jamais.
 */
@Service
@RequiredArgsConstructor
public class RapprochementFichesService {

    static final List<NatureRapprochement> NATURES = List.of(
            NatureRapprochement.DOUBLON_FICHE, NatureRapprochement.FICHE_LEGACY, NatureRapprochement.SITE_LIBELLE);
    private static final String DOSSIERS = "dossiers_employes";
    private static final String OBJET = "Rapprochement";

    private final MongoTemplate mongoTemplate;
    private final ProfilRepository profilRepository;
    private final ServiceDroits serviceDroits;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;
    private final EmployesLegacyMigration legacy;
    private final SitesAffectationsMigration sitesAffectations;
    private final Clock clock;

    public List<RapprochementFicheDto> lister(StatutRapprochement statut, NatureRapprochement nature) {
        Criteria c = Criteria.where("statut").is(statut == null ? StatutRapprochement.A_TRAITER : statut);
        c = nature != null && NATURES.contains(nature) ? c.and("nature").is(nature) : c.and("nature").in(NATURES);
        Set<String> reservees = fichesReservees();
        return mongoTemplate.find(new Query(c).with(Sort.by("nature", "creeLe", "id")), Rapprochement.class)
                .stream().map(r -> versDto(r, reservees)).toList();
    }

    public RapprochementFicheDto lire(String id) {
        return versDto(charger(id), fichesReservees());
    }

    public RapprochementFicheDto decider(String id, DecisionRapprochementFicheRequest d) {
        executeur.executer(() -> {
            DroitsEffectifs auteur = serviceDroits.pourEmail(currentUserProvider.currentEmail())
                    .filter(DroitsEffectifs::actif).orElseThrow(() -> new AccessDeniedException("Compte inactif"));
            Rapprochement cas = charger(id);
            if (d.version() != null && !d.version().equals(cas.getVersion())) {
                throw new OptimisticLockingFailureException("Le cas a été modifié entre-temps : rechargez-le.");
            }
            if (cas.getStatut() == StatutRapprochement.TRAITE) {
                throw new GardeFouComptesException(HttpStatus.CONFLICT, "DEJA_TRANCHE", "Ce cas a déjà été tranché : rechargez la liste.");
            }
            controlerAction(cas, d);
            Set<String> touchees = fichesTouchees(cas, d);
            if (auteur.employeId() != null && touchees.contains(auteur.employeId())) {
                throw GardeFouComptesException.autoModification();
            }
            Set<String> reservees = fichesReservees();
            if (!auteur.aLeProfil(Profil.DIRECTION) && touchees.stream().anyMatch(reservees::contains)) {
                throw GardeFouComptesException.reserveDirection();
            }

            Rapprochement avant = cas.toBuilder().build();
            String motif = d.motif().trim();
            cas.setStatut(StatutRapprochement.TRAITE);
            cas.setMajLe(clock.instant());
            cas.setDecision(Rapprochement.Decision.builder()
                    .action(d.action().name())
                    .cibleId(d.cibleId())
                    .motif(motif)
                    .auteurCompteId(auteur.compteId())
                    .auteurNom(currentUserProvider.currentUserNom())
                    .le(clock.instant())
                    .build());
            Rapprochement enregistre = mongoTemplate.save(cas);
            appliquer(enregistre, d);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, cas.getId(), null, avant, enregistre, motif);
            return enregistre;
        });
        return lire(id);
    }

    /** Actions permises selon le cas, et cible obligatoire et existante (400 / 404). */
    private void controlerAction(Rapprochement cas, DecisionRapprochementFicheRequest d) {
        Action a = d.action();
        switch (cas.getNature()) {
            case FICHE_LEGACY -> {
                exiger(a == Action.LIER || a == Action.CREER || a == Action.IGNORER,
                        "Une fiche legacy se lie à une fiche (LIER), crée une fiche (CREER) ou est ignorée (IGNORER).");
                if (a == Action.LIER) {
                    ficheExistante(d.cibleId());
                }
            }
            case DOUBLON_FICHE -> {
                if (DossiersNormalisationMigration.TELEPHONE_EN_DOUBLE.equals(cas.getMotif())) {
                    exiger(a == Action.LIER || a == Action.IGNORER,
                            "Un téléphone en double est rendu à une fiche du groupe (LIER) ou laissé de côté (IGNORER).");
                } else {
                    exiger(a == Action.DISTINCTS || a == Action.MEME_PERSONNE,
                            "Un doublon probable est déclaré DISTINCTS ou MEME_PERSONNE (sans fusion).");
                }
                if (a == Action.LIER || a == Action.MEME_PERSONNE) {
                    exiger(d.cibleId() != null && cas.getCandidatsIds().contains(d.cibleId()),
                            "Choisissez une fiche du groupe (cibleId).");
                }
            }
            case SITE_LIBELLE -> {
                exiger(a == Action.LIER || a == Action.IGNORER,
                        "Un libellé de site se rattache à un site (LIER) ou est ignoré (IGNORER).");
                if (a == Action.LIER) {
                    exiger(d.cibleId() != null && !d.cibleId().isBlank(), "Choisissez le site (cibleId).");
                    if (mongoTemplate.findById(d.cibleId(), SiteClient.class) == null) {
                        throw new ResourceNotFoundException("Site introuvable : " + d.cibleId());
                    }
                }
            }
            default -> throw new ResourceNotFoundException("Cas de rapprochement introuvable : " + cas.getId());
        }
    }

    /** Application par la migration, qui relit la décision de l'écran ; le téléphone, ici. */
    private void appliquer(Rapprochement cas, DecisionRapprochementFicheRequest d) {
        switch (cas.getNature()) {
            case FICHE_LEGACY -> legacy.executer(Map.of());
            case SITE_LIBELLE -> sitesAffectations.executer(Map.of());
            case DOUBLON_FICHE -> {
                if (d.action() == Action.LIER) {
                    rendreTelephone(d.cibleId());
                }
            }
            default -> { }
        }
    }

    /** Le numéro mis de côté par la 0031 revient à la fiche choisie (les autres fiches du groupe n'en ont plus). */
    private void rendreTelephone(String ficheId) {
        Document f = mongoTemplate.findById(ficheId, Document.class, DOSSIERS);
        String origine = f == null ? null : f.getString("telephoneOrigine");
        String normalise = Normalisation.telephone(origine).valeur();
        if (normalise == null) {
            throw new IllegalArgumentException("Le numéro mis de côté de cette fiche n'est pas un numéro valide : corrigez-le sur la fiche.");
        }
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(ficheId)),
                new Update().set("telephone", normalise).unset("telephoneOrigine").inc("version", 1), DOSSIERS);
    }

    private Set<String> fichesTouchees(Rapprochement cas, DecisionRapprochementFicheRequest d) {
        Set<String> ids = new LinkedHashSet<>();
        switch (cas.getNature()) {
            case FICHE_LEGACY -> {
                if (d.action() == Action.LIER) {
                    ids.add(d.cibleId());
                }
            }
            case DOUBLON_FICHE -> ids.addAll(cas.getCandidatsIds());
            case SITE_LIBELLE -> ids.addAll(fichesDuLibelle(cas.getObjetId()));
            default -> { }
        }
        return ids;
    }

    /** Fiches dont une affectation sans site porte ce libellé (clé normalisée de la 0030). */
    private List<String> fichesDuLibelle(String cle) {
        Query q = new Query(Criteria.where("affectations.0").exists(true));
        q.fields().include("affectations");
        List<String> ids = new ArrayList<>();
        for (Document f : mongoTemplate.find(q, Document.class, DOSSIERS)) {
            @SuppressWarnings("unchecked")
            List<Document> affectations = (List<Document>) f.get("affectations");
            boolean porte = affectations.stream().anyMatch(a -> a != null
                    && (a.getString("siteId") == null || a.getString("siteId").isBlank())
                    && cle.equals(Normalisation.texte(a.getString("site"))));
            if (porte) {
                ids.add(String.valueOf(f.get("_id")));
            }
        }
        return ids;
    }

    /** Fiches reliées à un compte qui porte DIRECTION ou ADMIN. */
    private Set<String> fichesReservees() {
        Set<String> reserves = new LinkedHashSet<>();
        profilRepository.findAll().stream()
                .filter(p -> Profil.DIRECTION.equals(p.getCode()) || Profil.ADMIN.equals(p.getCode()))
                .forEach(p -> reserves.add(p.getId()));
        Set<String> fiches = new LinkedHashSet<>();
        if (reserves.isEmpty()) {
            return fiches;
        }
        mongoTemplate.find(new Query(Criteria.where("employeId").ne(null).and("profilIds").in(reserves)), Compte.class)
                .forEach(c -> fiches.add(c.getEmployeId()));
        return fiches;
    }

    private void ficheExistante(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Choisissez la fiche du Personnel (cibleId).");
        }
        if (!mongoTemplate.exists(Query.query(Criteria.where("_id").is(id)), DOSSIERS)) {
            throw new ResourceNotFoundException("Fiche du Personnel introuvable : " + id);
        }
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private Rapprochement charger(String id) {
        Rapprochement r = mongoTemplate.findById(id, Rapprochement.class);
        if (r == null || !NATURES.contains(r.getNature())) {
            throw new ResourceNotFoundException("Cas de rapprochement introuvable : " + id);
        }
        return r;
    }

    private RapprochementFicheDto versDto(Rapprochement r, Set<String> reservees) {
        List<String> ficheIds = new ArrayList<>();
        List<RapprochementFicheDto.SiteCandidat> sites = new ArrayList<>();
        RapprochementFicheDto.ObjetRapproche objet = null;
        int concernees;
        switch (r.getNature()) {
            case SITE_LIBELLE -> {
                List<String> porteuses = fichesDuLibelle(r.getObjetId());
                concernees = porteuses.size();
                objet = new RapprochementFicheDto.ObjetRapproche(r.getObjetId(), null, null, null, null);
                for (String sid : r.getCandidatsIds()) {
                    SiteClient s = mongoTemplate.findById(sid, SiteClient.class);
                    if (s != null) {
                        sites.add(new RapprochementFicheDto.SiteCandidat(s.getId(), s.getCode(), s.getNom()));
                    }
                }
            }
            case FICHE_LEGACY -> {
                ficheIds.addAll(r.getCandidatsIds());
                Document l = documentLegacy(r.getCollectionObjet(), r.getObjetId());
                if (l != null) {
                    String agentId = l.getString("agentId") != null ? l.getString("agentId") : l.getString("codeSecret");
                    objet = new RapprochementFicheDto.ObjetRapproche(null, l.getString("nom"), l.getString("prenom"),
                            l.getString("matricule"), agentId);
                }
                concernees = ficheIds.size();
            }
            default -> {
                ficheIds.addAll(r.getCandidatsIds());
                concernees = ficheIds.size();
            }
        }
        List<RapprochementFicheDto.FicheConcernee> fiches = new ArrayList<>();
        for (String fid : ficheIds) {
            Document f = mongoTemplate.findById(fid, Document.class, DOSSIERS);
            if (f != null) {
                fiches.add(new RapprochementFicheDto.FicheConcernee(fid, f.getString("matricule"), f.getString("nom"),
                        f.getString("prenom"), f.getString("poste"), f.getString("departement"), f.getString("statut"),
                        reservees.contains(fid)));
            }
        }
        Rapprochement.Decision dec = r.getDecision();
        return new RapprochementFicheDto(r.getId(), r.getNature(), r.getCollectionObjet(), r.getObjetId(), r.getMotif(),
                objet, fiches, sites, concernees, r.getStatut(),
                dec == null ? null : new RapprochementFicheDto.DecisionFiche(dec.getAction(), dec.getCibleId(), dec.getMotif(),
                        dec.getAuteurNom(), dec.getLe()),
                r.getCreeLe(), r.getVersion());
    }

    /** Document legacy, dans sa collection ou son archive (0033), par id texte ou ObjectId. */
    private Document documentLegacy(String collection, String id) {
        for (String c : List.of(collection, EmployesLegacyMigration.ARCHIVES.getOrDefault(collection, collection))) {
            Document d = mongoTemplate.findById(id, Document.class, c);
            if (d == null && ObjectId.isValid(id)) {
                d = mongoTemplate.findById(new ObjectId(id), Document.class, c);
            }
            if (d != null) {
                return d;
            }
        }
        return null;
    }
}
