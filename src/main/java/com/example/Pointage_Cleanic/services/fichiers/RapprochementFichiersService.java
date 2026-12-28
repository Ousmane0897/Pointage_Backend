package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementFichierRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementFichierDto;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementTiersDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.migrations.FichiersGridFsMigration;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * « Fichiers à vérifier » (lot 1 / 1i, Q4 : un écran commun pour tous les modules ; migration 0055).
 * Chaque compte ne voit que les cas des fichiers qu'il peut lire (droit sur le propriétaire, périmètre,
 * règle de santé pour un justificatif) ; la décision exige en plus VALIDATION sur le module du
 * propriétaire ({@link ControleAccesFichier#exigerDecision}).
 *
 * <p>La décision est contrôlée par la règle de la migration ({@link FichiersGridFsMigration#refus}),
 * enregistrée sur le cas, puis appliquée en rejouant la partie « décisions » de la migration, dans une
 * seule transaction tracée au journal d'audit (le cas ; le fichier retiré). Refus : 400 (RETIRER pour un
 * fichier seulement trop volumineux), 409 (cas déjà tranché ou modifié entre-temps).
 */
@Service
@RequiredArgsConstructor
public class RapprochementFichiersService {

    private static final NatureRapprochement NATURE = NatureRapprochement.FICHIER_A_VERIFIER;
    private static final String OBJET = "Rapprochement";
    private static final String OBJET_FICHIER = "Fichier";
    /** Au plus autant de cas par liste (les cas devraient être rares) ; la liste dit s'il en reste. */
    public static final int LIMITE = 200;

    private final MongoTemplate mongoTemplate;
    private final ControleAccesFichier controle;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;
    private final FichiersGridFsMigration migration;
    private final Clock clock;

    public List<RapprochementFichierDto> lister(StatutRapprochement statut) {
        List<Rapprochement> cas = mongoTemplate.find(new Query(Criteria.where("nature").is(NATURE)
                        .and("statut").is(statut == null ? StatutRapprochement.A_TRAITER : statut))
                .with(Sort.by("creeLe", "id")), Rapprochement.class);
        Map<String, Fichier> fichiers = fichiers(cas);
        List<RapprochementFichierDto> l = new ArrayList<>();
        for (Rapprochement r : cas) {
            Fichier f = echec(r) ? place(r) : fichiers.get(r.getObjetId());
            if (f != null && lisible(f)) {
                l.add(versDto(r, f));
                if (l.size() == LIMITE) {
                    break;
                }
            }
        }
        return l;
    }

    public RapprochementFichierDto lire(String id) {
        Rapprochement r = charger(id);
        Fichier f = echec(r) ? place(r) : fichier(r);
        if (f == null) {
            throw new ResourceNotFoundException("Fichier à vérifier introuvable : " + id);
        }
        controle.exiger(f.getProprietaire().getType(), f.getProprietaire().getId(), f.getCategorie(),
                ControleAccesFichier.Action.LIRE);
        return versDto(r, f);
    }

    public RapprochementFichierDto decider(String id, DecisionRapprochementFichierRequest d) {
        Rapprochement lu = charger(id);
        if (echec(lu)) {
            lire(id); // droit de lecture : 403 / 404 avant le 400
            throw new IllegalArgumentException("Copie impossible au démarrage : rien à décider ici. Le fichier reste "
                    + "servi depuis la fiche de son propriétaire ; l'équipe de développement le reprend.");
        }
        Fichier f = fichier(lu);
        controle.exigerDecision(f.getProprietaire().getType(), f.getProprietaire().getId(), f.getCategorie());
        if (FichiersGridFsMigration.refus(lu.getMotif(), d.action().name()) != null) {
            throw new IllegalArgumentException("Un fichier seulement trop volumineux reste lisible : il se conserve. "
                    + "Pour le remplacer, déposez une version plus légère depuis la fiche de son propriétaire.");
        }
        executeur.executer(() -> {
            Rapprochement cas = charger(id);
            if (d.version() != null && !d.version().equals(cas.getVersion())) {
                throw new OptimisticLockingFailureException("Le cas a été modifié entre-temps : rechargez-le.");
            }
            if (cas.getStatut() == StatutRapprochement.TRAITE) {
                throw new StockConflitException("Ce cas a déjà été tranché : rechargez la liste.");
            }
            Rapprochement avant = cas.toBuilder().build();
            Fichier fichierAvant = fichier(cas);
            String motif = d.motif().trim();
            cas.setStatut(StatutRapprochement.TRAITE);
            cas.setMajLe(clock.instant());
            cas.setDecision(Rapprochement.Decision.builder()
                    .action(d.action().name())
                    .motif(motif)
                    .auteurCompteId(currentUserProvider.currentUserId())
                    .auteurNom(currentUserProvider.currentUserNom())
                    .le(clock.instant())
                    .build());
            Rapprochement enregistre = mongoTemplate.save(cas);

            migration.rejouer();

            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, cas.getId(), null, avant, enregistre, motif);
            Fichier fichierApres = mongoTemplate.findById(fichierAvant.getId(), Fichier.class);
            if (fichierApres != null && fichierApres.getStatut() != fichierAvant.getStatut()) {
                journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET_FICHIER, fichierAvant.getId(), null,
                        fichierAvant, fichierApres, "Fichier à vérifier " + cas.getId() + " : " + motif);
            }
            return enregistre;
        });
        return lire(id);
    }

    /** Cas d'un élément que la migration n'a pas pu copier : pas de fichier, la clé désigne la place. */
    private static boolean echec(Rapprochement r) {
        return FichiersGridFsMigration.ECHEC_COPIE.equals(r.getMotif()) && !Fichier.COLLECTION.equals(r.getCollectionObjet());
    }

    /**
     * Place d'un élément non copié, décrite comme un fichier sans contenu (type, propriétaire,
     * emplacement, catégorie), pour le contrôle de droit et l'affichage ; {@code null} si la clé est illisible.
     */
    private static Fichier place(Rapprochement r) {
        String[] p = r.getObjetId().split(":", 3);
        if (p.length != 3) {
            return null;
        }
        com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier type;
        try {
            type = com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier.valueOf(p[0]);
        } catch (IllegalArgumentException e) {
            return null;
        }
        FichiersGridFsMigration.Emplacement e = FichiersGridFsMigration.emplacement(type, p[2]);
        if (e == null) {
            return null;
        }
        return Fichier.builder().proprietaire(new Fichier.Proprietaire(type, p[1])).emplacement(p[2])
                .categorie(e.categorie()).build();
    }

    private boolean lisible(Fichier f) {
        try {
            controle.exiger(f.getProprietaire().getType(), f.getProprietaire().getId(), f.getCategorie(),
                    ControleAccesFichier.Action.LIRE);
            return true;
        } catch (AccessDeniedException | ResourceNotFoundException e) {
            return false;
        }
    }

    private Rapprochement charger(String id) {
        Rapprochement r = mongoTemplate.findById(id, Rapprochement.class);
        if (r == null || r.getNature() != NATURE) {
            throw new ResourceNotFoundException("Fichier à vérifier introuvable : " + id);
        }
        return r;
    }

    private Fichier fichier(Rapprochement r) {
        Fichier f = mongoTemplate.findById(r.getObjetId(), Fichier.class);
        if (f == null) {
            throw new ResourceNotFoundException("Fichier introuvable : " + r.getObjetId());
        }
        return f;
    }

    /** Fichiers des cas, en une requête. */
    private Map<String, Fichier> fichiers(List<Rapprochement> cas) {
        List<String> ids = cas.stream().filter(r -> !echec(r)).map(Rapprochement::getObjetId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mongoTemplate.find(new Query(Criteria.where("_id").in(ids)), Fichier.class).stream()
                .collect(Collectors.toMap(Fichier::getId, Function.identity(), (a, b) -> a));
    }

    private RapprochementFichierDto versDto(Rapprochement r, Fichier f) {
        Rapprochement.Decision dec = r.getDecision();
        boolean echec = echec(r);
        return new RapprochementFichierDto(r.getId(), r.getMotif(), f.getId(), f.getNomOriginal(), f.getMimeType(),
                f.getMimeTypeDeclare(), f.getTaille(), f.getCategorie(), f.getStatut(), f.getProprietaire().getType(),
                f.getProprietaire().getId(), f.getEmplacement(), echec ? List.of() : FichiersGridFsMigration.actions(r.getMotif()),
                !echec && r.getStatut() == StatutRapprochement.A_TRAITER && controle.peutDecider(f.getProprietaire().getType()),
                r.getStatut(),
                dec == null ? null : new RapprochementTiersDto.Decision(dec.getAction(), dec.getCibleId(), dec.getMotif(),
                        dec.getAuteurNom(), dec.getLe()),
                r.getCreeLe(), r.getVersion(), echec ? null : "/api/fichiers/" + f.getId());
    }
}
