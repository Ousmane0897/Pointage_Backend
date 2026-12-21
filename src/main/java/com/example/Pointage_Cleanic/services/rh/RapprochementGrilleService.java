package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementGrilleRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementGrilleDto;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementTiersDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.ModePaiement;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.migrations.GrilleChampsPaieMigration;
import com.example.Pointage_Cleanic.security.Sensible;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * « Cas à trancher » des champs de paie personnels des grilles (lot 1 / 1f, migration 0052) : lecture
 * en LECTURE, décision en VALIDATION sur {@code rh.grilleSalariale} (contrôleur).
 *
 * <p>Comme pour les tiers, la décision est contrôlée par la règle de la migration
 * ({@link GrilleChampsPaieMigration#refus}), enregistrée sur le cas, puis appliquée en rejouant la
 * migration, dans une seule transaction tracée au journal d'audit (le cas, la grille, l'employé dont
 * le mode de paiement change ; valeurs de paie masquées). Refus : 400 (action hors du champ), 409
 * {@code PLUSIEURS_EMPLOYES}, {@code AUCUN_EMPLOYE} ou {@code CONFLIT_CHAMP}.
 */
@Service
@RequiredArgsConstructor
public class RapprochementGrilleService {

    private static final NatureRapprochement NATURE = NatureRapprochement.GRILLE_CHAMP_PAIE;
    private static final String OBJET = "Rapprochement";

    private final MongoTemplate mongoTemplate;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;
    private final GrilleChampsPaieMigration migration;
    private final Clock clock;

    /** Mode de paiement d'un employé, tel qu'il est tracé au journal (masqué). */
    record ModePaiementAudit(@Sensible(DroitSensible.SALAIRES) ModePaiement modePaiement) {
    }

    public List<RapprochementGrilleDto> lister(StatutRapprochement statut) {
        List<Rapprochement> cas = mongoTemplate.find(new Query(Criteria.where("nature").is(NATURE)
                        .and("statut").is(statut == null ? StatutRapprochement.A_TRAITER : statut))
                .with(Sort.by("objetId", "id")), Rapprochement.class);
        return versDto(cas);
    }

    public RapprochementGrilleDto lire(String id) {
        return versDto(List.of(charger(id))).get(0);
    }

    public RapprochementGrilleDto decider(String id, DecisionRapprochementGrilleRequest d) {
        executeur.executer(() -> {
            Rapprochement cas = charger(id);
            if (d.version() != null && !d.version().equals(cas.getVersion())) {
                throw new OptimisticLockingFailureException("Le cas a été modifié entre-temps : rechargez-le.");
            }
            if (cas.getStatut() == StatutRapprochement.TRAITE) {
                throw new StockConflitException("Ce cas a déjà été tranché : rechargez la liste.");
            }
            String grilleId = grilleId(cas);
            String champ = champ(cas);
            CategorieProfessionnelle grille = mongoTemplate.findById(grilleId, CategorieProfessionnelle.class);
            Document brute = grille == null ? null : mongoTemplate.getCollection(GrilleChampsPaieMigration.COLLECTION)
                    .find(new Document("_id", cle(grilleId))).first();
            String valeur = brute != null && brute.get("paieOrigine") instanceof Document p ? p.getString(champ) : null;
            if (valeur == null || valeur.isBlank()) {
                throw new StockConflitException("Ce champ de paie n'est plus à trancher : rechargez la liste.");
            }
            List<Document> employes = migration.employesActifs(grille.getCode());
            controler(migration.refus(champ, valeur, d.action().name(), null, employes), employes.size());

            Rapprochement avant = cas.toBuilder().build();
            String motif = d.motif().trim();
            cas.setStatut(StatutRapprochement.TRAITE);
            cas.setMajLe(clock.instant());
            cas.setDecision(Rapprochement.Decision.builder()
                    .action(d.action().name())
                    .cibleId(d.action() == DecisionRapprochementGrilleRequest.Action.EMPLOYE
                            ? GrilleChampsPaieMigration.idTexte(employes.get(0).get("_id")) : null)
                    .motif(motif)
                    .auteurCompteId(currentUserProvider.currentUserId())
                    .auteurNom(currentUserProvider.currentUserNom())
                    .le(clock.instant())
                    .build());
            Rapprochement enregistre = mongoTemplate.save(cas);
            DossierEmploye employeAvant = d.action() == DecisionRapprochementGrilleRequest.Action.EMPLOYE
                    ? mongoTemplate.findById(GrilleChampsPaieMigration.idTexte(employes.get(0).get("_id")), DossierEmploye.class)
                    : null;

            migration.rejouer();

            String motifAudit = "Cas à trancher " + cas.getId() + " : " + motif;
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, cas.getId(), null, avant, enregistre, motif);
            CategorieProfessionnelle grilleApres = mongoTemplate.findById(grilleId, CategorieProfessionnelle.class);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, CategorieProfessionnelleService.OBJET, grilleId,
                    grille.getCode(), grille, grilleApres, motifAudit);
            if (employeAvant != null) {
                DossierEmploye employeApres = mongoTemplate.findById(employeAvant.getId(), DossierEmploye.class);
                journalAudit.enregistrer(ActionAudit.MODIFICATION, "DOSSIER_EMPLOYE", employeAvant.getId(),
                        employeAvant.getMatricule(), new ModePaiementAudit(employeAvant.getModePaiement()),
                        new ModePaiementAudit(employeApres.getModePaiement()), motifAudit);
            }
            return enregistre;
        });
        return lire(id);
    }

    private static void controler(String refus, int employes) {
        if (refus == null) {
            return;
        }
        switch (refus) {
            case GrilleChampsPaieMigration.PLUSIEURS_EMPLOYES -> throw ReferentielTiersException.plusieursEmployes(
                    employes + " employés actifs sont rattachés à cette grille : une valeur personnelle ne se recopie "
                            + "pas à plusieurs personnes. Saisissez-la sur la fiche de l'employé concerné, puis ignorez-la ici.");
            case GrilleChampsPaieMigration.AUCUN_EMPLOYE -> throw ReferentielTiersException.aucunEmploye(
                    "Aucun employé actif n'est rattaché à cette grille : il n'y a personne à qui recopier la valeur.");
            case GrilleChampsPaieMigration.CONFLIT_CHAMP -> throw ReferentielTiersException.conflitChamp(
                    "Une autre valeur est déjà renseignée : elle n'est jamais remplacée. Ignorez celle-ci ou corrigez "
                            + "la valeur en place à son écran.");
            default -> throw new IllegalArgumentException(
                    "Décision impossible pour ce champ : EMPLOYEUR ou IGNORER pour un n° IPRES ou CSS, EMPLOYE ou "
                            + "IGNORER pour un RIB ou une banque.");
        }
    }

    private Rapprochement charger(String id) {
        Rapprochement r = mongoTemplate.findById(id, Rapprochement.class);
        if (r == null || r.getNature() != NATURE) {
            throw new ResourceNotFoundException("Cas à trancher introuvable : " + id);
        }
        return r;
    }

    /** Grilles et employés lus en une requête chacun. */
    private List<RapprochementGrilleDto> versDto(List<Rapprochement> cas) {
        List<Object> grilleIds = cas.stream().map(RapprochementGrilleService::grilleId).distinct()
                .map(RapprochementGrilleService::cle).toList();
        Map<String, Document> grilles = new HashMap<>();
        if (!grilleIds.isEmpty()) {
            mongoTemplate.getCollection(GrilleChampsPaieMigration.COLLECTION)
                    .find(new Document("_id", new Document("$in", grilleIds)))
                    .forEach(g -> grilles.put(GrilleChampsPaieMigration.idTexte(g.get("_id")), g));
        }
        List<Object> employeIds = cas.stream().flatMap(r -> r.getCandidatsIds().stream()).distinct()
                .map(RapprochementGrilleService::cle).toList();
        Map<String, Document> employes = new HashMap<>();
        if (!employeIds.isEmpty()) {
            mongoTemplate.getCollection("dossiers_employes").find(new Document("_id", new Document("$in", employeIds)))
                    .projection(new Document("matricule", 1).append("nom", 1).append("prenom", 1))
                    .forEach(e -> employes.put(GrilleChampsPaieMigration.idTexte(e.get("_id")), e));
        }
        List<RapprochementGrilleDto> l = new ArrayList<>();
        for (Rapprochement r : cas) {
            Document g = grilles.get(grilleId(r));
            String champ = champ(r);
            String valeur = g != null && g.get("paieOrigine") instanceof Document p ? p.getString(champ) : null;
            List<RapprochementGrilleDto.Employe> candidats = r.getCandidatsIds().stream().map(employes::get)
                    .filter(e -> e != null)
                    .map(e -> new RapprochementGrilleDto.Employe(GrilleChampsPaieMigration.idTexte(e.get("_id")),
                            e.getString("matricule"), e.getString("nom"), e.getString("prenom")))
                    .toList();
            Rapprochement.Decision dec = r.getDecision();
            l.add(new RapprochementGrilleDto(r.getId(), r.getMotif(), grilleId(r),
                    g == null ? null : g.getString("code"), g == null ? null : g.getString("libelle"), champ,
                    r.getStatut() == StatutRapprochement.TRAITE ? null : valeur, actions(champ), candidats, r.getStatut(),
                    dec == null ? null : new RapprochementTiersDto.Decision(dec.getAction(), dec.getCibleId(),
                            dec.getMotif(), dec.getAuteurNom(), dec.getLe()),
                    r.getCreeLe(), r.getVersion()));
        }
        return l;
    }

    private static List<String> actions(String champ) {
        return GrilleChampsPaieMigration.CHAMPS_EMPLOYEUR.containsKey(champ)
                ? List.of(GrilleChampsPaieMigration.EMPLOYEUR, GrilleChampsPaieMigration.IGNORER)
                : List.of(GrilleChampsPaieMigration.EMPLOYE, GrilleChampsPaieMigration.IGNORER);
    }

    private static String grilleId(Rapprochement r) {
        int i = r.getObjetId().lastIndexOf(':');
        return i < 0 ? r.getObjetId() : r.getObjetId().substring(0, i);
    }

    private static String champ(Rapprochement r) {
        int i = r.getObjetId().lastIndexOf(':');
        return i < 0 ? null : r.getObjetId().substring(i + 1);
    }

    private static Object cle(String id) {
        return ObjectId.isValid(id) ? new ObjectId(id) : id;
    }
}
