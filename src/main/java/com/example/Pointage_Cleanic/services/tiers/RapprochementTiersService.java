package com.example.Pointage_Cleanic.services.tiers;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementTiersRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementTiersRequest.Action;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementTiersDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.migrations.ClientsRepriseMigration;
import com.example.Pointage_Cleanic.migrations.FournisseursRepriseMigration;
import com.example.Pointage_Cleanic.migrations.RepriseTiers;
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
 * « Cas à trancher » des tiers (lot 1 / 1f) : cas laissés par les reprises 0049 (clients, nature
 * {@code CLIENT_TEXTE}, écran du Commercial) et 0050 (fournisseurs, nature {@code FOURNISSEUR_TEXTE},
 * écran des Finances). Lecture en LECTURE, décision en VALIDATION sur {@code commercial.clients} ou
 * {@code finances.fournisseurs} (contrôleurs).
 *
 * <p>Comme en 1d et 1e, la décision est enregistrée sur le cas puis appliquée en rejouant la
 * migration, qui relit les décisions de l'écran : une seule règle d'application, celle qui est
 * testée. Le tout dans une seule transaction ({@link ExecuteurTransactionnel}, écritures brutes de
 * la migration comprises : la session suit le {@code MongoTemplate}), tracé au journal d'audit :
 * le cas, la fiche fusionnée et chaque document rattaché à la fiche gardée. Une fiche encore désignée par un
 * contrat client ne se fusionne pas (409 {@code TIERS_UTILISE}).
 */
@Service
@RequiredArgsConstructor
public class RapprochementTiersService {

    private static final String OBJET = "Rapprochement";

    private final MongoTemplate mongoTemplate;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;
    private final RepriseTiers reprise;
    private final ClientsRepriseMigration clients;
    private final FournisseursRepriseMigration fournisseurs;
    private final Clock clock;

    public List<RapprochementTiersDto> lister(NatureRapprochement nature, StatutRapprochement statut) {
        Query q = new Query(Criteria.where("nature").is(nature)
                .and("statut").is(statut == null ? StatutRapprochement.A_TRAITER : statut))
                .with(Sort.by("motif", "creeLe", "id"));
        List<Rapprochement> cas = mongoTemplate.find(q, Rapprochement.class);
        List<String> ids = new ArrayList<>();
        cas.forEach(r -> {
            ids.addAll(r.getCandidatsIds());
            ids.add(r.getObjetId());
        });
        Map<String, Document> fiches = fiches(collectionFiches(nature), ids);
        return cas.stream().map(r -> versDto(r, fiches)).toList();
    }

    public RapprochementTiersDto lire(NatureRapprochement nature, String id) {
        Rapprochement r = charger(nature, id);
        List<String> ids = new ArrayList<>(r.getCandidatsIds());
        ids.add(r.getObjetId());
        return versDto(r, fiches(collectionFiches(nature), ids));
    }

    public RapprochementTiersDto decider(NatureRapprochement nature, String id, DecisionRapprochementTiersRequest d) {
        executeur.executer(() -> {
            Rapprochement cas = charger(nature, id);
            if (d.version() != null && !d.version().equals(cas.getVersion())) {
                throw new OptimisticLockingFailureException("Le cas a été modifié entre-temps : rechargez-le.");
            }
            if (cas.getStatut() == StatutRapprochement.TRAITE) {
                throw new StockConflitException("Ce cas a déjà été tranché : rechargez la liste.");
            }
            controler(cas, d);
            Rapprochement avant = cas.toBuilder().build();
            String motif = d.motif().trim();
            cas.setStatut(StatutRapprochement.TRAITE);
            cas.setMajLe(clock.instant());
            cas.setDecision(Rapprochement.Decision.builder()
                    .action(d.action().name())
                    .cibleId(d.action() == Action.LIER ? d.cibleId().strip() : null)
                    .motif(motif)
                    .auteurCompteId(currentUserProvider.currentUserId())
                    .auteurNom(currentUserProvider.currentUserNom())
                    .le(clock.instant())
                    .build());
            Rapprochement enregistre = mongoTemplate.save(cas);
            Map<Cle, Document> touches = d.action() == Action.LIER ? touches(cas, d.cibleId().strip()) : Map.of();
            if (nature == NatureRapprochement.CLIENT_TEXTE) {
                clients.rejouer();
            } else {
                fournisseurs.rejouer();
            }
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, cas.getId(), null, avant, enregistre, motif);
            tracer(cas, touches, motif);
            return enregistre;
        });
        return lire(nature, id);
    }

    /** Un document d'une collection. */
    private record Cle(String collection, Object id) {
    }

    /**
     * Ce que la décision LIER va modifier, relu avant la migration rejouée : la fiche fusionnée et
     * les documents qui la désignent ({@code TIERS_PROCHE}), le document ({@code TIERS_AMBIGU}) ou
     * l'article ({@code FOURNISSEUR_DIVERGENT}).
     */
    private Map<Cle, Document> touches(Rapprochement cas, String cibleId) {
        Map<Cle, Document> m = new java.util.LinkedHashMap<>();
        if (RepriseTiers.TIERS_PROCHE.equals(cas.getMotif())) {
            RepriseTiers.Config cfg = cas.getNature() == NatureRapprochement.CLIENT_TEXTE
                    ? ClientsRepriseMigration.CONFIG : FournisseursRepriseMigration.CONFIG;
            Document fiche = document(cas.getCollectionObjet(), cas.getObjetId());
            if (fiche != null) {
                m.put(new Cle(cas.getCollectionObjet(), fiche.get("_id")), fiche);
            }
            for (RepriseTiers.Source s : cfg.sources()) {
                if (s.champId() != null) {
                    mongoTemplate.getCollection(s.collection()).find(new Document(s.champId(), cas.getObjetId()))
                            .forEach(doc -> m.put(new Cle(s.collection(), doc.get("_id")), doc));
                }
            }
        } else {
            Document doc = document(cas.getCollectionObjet(), cas.getObjetId());
            if (doc != null) {
                m.put(new Cle(cas.getCollectionObjet(), doc.get("_id")), doc);
            }
        }
        return m;
    }

    /**
     * Journal d'audit complet de la décision, dans sa transaction : une ligne par document modifié
     * par la migration rejouée (DESACTIVATION pour la fiche fusionnée, MODIFICATION pour chaque
     * document rattaché à la fiche gardée), avec le différentiel et le motif.
     */
    private void tracer(Rapprochement cas, Map<Cle, Document> touches, String motif) {
        String motifAudit = "Cas à trancher " + cas.getId() + " : " + motif;
        for (Map.Entry<Cle, Document> e : touches.entrySet()) {
            Document apres = mongoTemplate.getCollection(e.getKey().collection())
                    .find(new Document("_id", e.getKey().id())).first();
            if (apres == null || apres.equals(e.getValue())) {
                continue;
            }
            boolean fiche = e.getKey().collection().equals(collectionFiches(cas.getNature()));
            journalAudit.enregistrer(fiche ? ActionAudit.DESACTIVATION : ActionAudit.MODIFICATION,
                    typeObjet(e.getKey().collection()), idTexte(e.getKey().id()), numero(apres),
                    e.getValue(), apres, motifAudit);
        }
    }

    private static String typeObjet(String collection) {
        return switch (collection) {
            case Client.COLLECTION -> "CLIENT";
            case Fournisseur.COLLECTION -> "FOURNISSEUR";
            case "sites_clients" -> "SITE_CLIENT";
            case ProduitStock.COLLECTION -> "ARTICLE";
            case "stockv2_bons_sortie" -> "BonSortie";
            case "stockv2_bons_entree" -> "BonEntree";
            case "stockv2_chantiers" -> "Chantier";
            case "production_chimie_mouvements_stock" -> "MouvementStockChimie";
            default -> collection;
        };
    }

    private static String numero(Document d) {
        Object piece = d.get("piece");
        if (piece instanceof Document p && p.getString("numero") != null) {
            return p.getString("numero");
        }
        return d.getString("reference") != null ? d.getString("reference") : d.getString("code");
    }

    /** Actions permises selon le cas, et cible valable (400 ; 409 si la fiche ne peut pas être fusionnée). */
    private void controler(Rapprochement cas, DecisionRapprochementTiersRequest d) {
        String collection = collectionFiches(cas.getNature());
        boolean lier = d.action() == Action.LIER;
        switch (cas.getMotif()) {
            case RepriseTiers.TIERS_AMBIGU -> exiger(lier, "Un texte porté par plusieurs fiches se lie à l'une d'elles (LIER).");
            case RepriseTiers.TIERS_PROCHE, FournisseursRepriseMigration.FOURNISSEUR_DIVERGENT -> { }
            default -> throw new IllegalArgumentException("Motif de cas inconnu : " + cas.getMotif());
        }
        if (!lier) {
            return;
        }
        exiger(d.cibleId() != null && !d.cibleId().isBlank(), "Choisissez la fiche à garder (cibleId).");
        String cible = d.cibleId().strip();
        Document fiche = document(collection, cible);
        exiger(fiche != null, "Fiche introuvable : " + cible);
        exiger(fiche.getBoolean("actif", false), "La fiche choisie est désactivée.");
        if (RepriseTiers.TIERS_PROCHE.equals(cas.getMotif())) {
            exiger(!cible.equals(cas.getObjetId()), "Une fiche ne se fusionne pas avec elle-même.");
            RepriseTiers.Config cfg = cas.getNature() == NatureRapprochement.CLIENT_TEXTE
                    ? ClientsRepriseMigration.CONFIG : FournisseursRepriseMigration.CONFIG;
            String bloquant = reprise.bloquant(cfg, cas.getObjetId());
            if (bloquant != null) {
                throw ReferentielTiersException.tiersUtilise(
                        "Cette fiche est encore désignée par un contrat client : elle ne peut pas être fusionnée.");
            }
        }
    }

    private Rapprochement charger(NatureRapprochement nature, String id) {
        Rapprochement r = mongoTemplate.findById(id, Rapprochement.class);
        if (r == null || r.getNature() != nature) {
            throw new ResourceNotFoundException("Cas à trancher introuvable : " + id);
        }
        return r;
    }

    private RapprochementTiersDto versDto(Rapprochement r, Map<String, Document> fiches) {
        List<RapprochementTiersDto.Tiers> candidats = r.getCandidatsIds().stream().map(fiches::get)
                .filter(f -> f != null).map(RapprochementTiersService::tiers).toList();
        Rapprochement.Decision dec = r.getDecision();
        return new RapprochementTiersDto(r.getId(), r.getNature(), r.getCollectionObjet(), r.getObjetId(), r.getMotif(),
                objet(r, fiches), candidats, r.getStatut(),
                dec == null ? null : new RapprochementTiersDto.Decision(dec.getAction(), dec.getCibleId(), dec.getMotif(),
                        dec.getAuteurNom(), dec.getLe()),
                r.getCreeLe(), r.getVersion());
    }

    private RapprochementTiersDto.Objet objet(Rapprochement r, Map<String, Document> fiches) {
        if (collectionFiches(r.getNature()).equals(r.getCollectionObjet())) {
            Document f = fiches.get(r.getObjetId());
            return f == null ? null : new RapprochementTiersDto.Objet(f.getString("code"), f.getString("raisonSociale"),
                    f.getBoolean("actif", false) ? null : "Fiche désactivée");
        }
        if (FournisseursRepriseMigration.FOURNISSEUR_DIVERGENT.equals(r.getMotif())) {
            Document a = document(ProduitStock.COLLECTION, r.getObjetId());
            if (a == null) {
                return null;
            }
            List<String> extensions = new ArrayList<>();
            for (String c : List.of(FournisseursRepriseMigration.MATIERES_PREMIERES, FournisseursRepriseMigration.PHYTO)) {
                mongoTemplate.getCollection(c).find(new Document("articleId", r.getObjetId()))
                        .forEach(e -> extensions.add(e.getString("fournisseurOrigine")));
            }
            return new RapprochementTiersDto.Objet(a.getString("code"), a.getString("libelle"),
                    "Article : " + a.getString("fournisseurPrincipal") + " ; extension : " + String.join(", ", extensions));
        }
        Document d = document(r.getCollectionObjet(), r.getObjetId());
        if (d == null) {
            return null;
        }
        String texte = RepriseTiers.lireChemin(d, switch (r.getCollectionObjet()) {
            case "stockv2_bons_sortie" -> "destinataire.clientNom";
            case "stockv2_chantiers" -> "client";
            case "sites_clients" -> "raisonSociale";
            case ProduitStock.COLLECTION -> "fournisseurPrincipal";
            default -> "fournisseur";
        });
        String reference = d.getString("reference") != null ? d.getString("reference")
                : d.getString("code") != null ? d.getString("code") : d.getString("nom");
        return new RapprochementTiersDto.Objet(reference, texte, r.getCollectionObjet());
    }

    private static RapprochementTiersDto.Tiers tiers(Document f) {
        return new RapprochementTiersDto.Tiers(idTexte(f.get("_id")), f.getString("code"), f.getString("raisonSociale"),
                f.getBoolean("actif", false));
    }

    /** Fiches lues en une requête. */
    private Map<String, Document> fiches(String collection, List<String> ids) {
        List<Object> cles = ids.stream().filter(i -> i != null).distinct()
                .map(i -> ObjectId.isValid(i) ? (Object) new ObjectId(i) : i).toList();
        Map<String, Document> m = new HashMap<>();
        if (!cles.isEmpty()) {
            mongoTemplate.getCollection(collection).find(new Document("_id", new Document("$in", cles)))
                    .forEach(f -> m.put(idTexte(f.get("_id")), f));
        }
        return m;
    }

    private Document document(String collection, String id) {
        return mongoTemplate.getCollection(collection)
                .find(new Document("_id", ObjectId.isValid(id) ? new ObjectId(id) : id)).first();
    }

    static String collectionFiches(NatureRapprochement nature) {
        return switch (nature) {
            case CLIENT_TEXTE -> Client.COLLECTION;
            case FOURNISSEUR_TEXTE -> Fournisseur.COLLECTION;
            default -> throw new IllegalArgumentException("Nature hors tiers : " + nature);
        };
    }

    private static String idTexte(Object id) {
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
