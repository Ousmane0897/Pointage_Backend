package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementArticleRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementArticleRequest.Action;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementArticleDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.migrations.ArticlesFamillesMigration;
import com.example.Pointage_Cleanic.migrations.ArticlesLegacyMigration;
import com.example.Pointage_Cleanic.migrations.MaterielArticlesMigration;
import com.example.Pointage_Cleanic.migrations.MatieresPremieresArticlesMigration;
import com.example.Pointage_Cleanic.migrations.PhytoArticlesMigration;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.parametres.ListeChoixService;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielArticleLecture;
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
import java.util.List;
import java.util.Map;

/**
 * « Cas à trancher » du catalogue (lot 1 / 1e) : cas laissés par les migrations 0040 (famille),
 * 0041 (ancien catalogue), 0043 (matières premières), 0044 (produits phyto) et 0045 (parc
 * matériel). Lecture avec {@code stock.catalogue} en LECTURE, décision en VALIDATION (écart E4).
 *
 * <p>Comme en 1d, la décision est enregistrée sur le cas puis appliquée en rejouant la migration
 * concernée, qui relit les décisions de l'écran : une seule règle d'application, celle qui est
 * testée. Un reclassement proposé est posé par {@link ArticlesFamillesMigration#appliquerReclassement}
 * (la 0040 tient un reclassement tranché à l'écran pour déjà appliqué). Le tout en transaction, tracé au journal d'audit. Q-e4 : la Direction valide
 * les regroupements du parc et les reclassements (profil DIRECTION : VALIDATION sur le catalogue).
 */
@Service
@RequiredArgsConstructor
public class RapprochementArticlesService {

    static final List<NatureRapprochement> NATURES = List.of(NatureRapprochement.ARTICLE_FAMILLE,
            NatureRapprochement.ARTICLE_LEGACY, NatureRapprochement.ARTICLE_MP, NatureRapprochement.ARTICLE_PHYTO,
            NatureRapprochement.ARTICLE_MATERIEL);
    private static final String OBJET = "Rapprochement";

    private final MongoTemplate mongoTemplate;
    private final CurrentUserProvider currentUserProvider;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;
    private final ListeChoixService listes;
    private final ReferentielArticleLecture referentiel;
    private final ArticlesFamillesMigration familles;
    private final ArticlesLegacyMigration legacy;
    private final MatieresPremieresArticlesMigration matieres;
    private final PhytoArticlesMigration phyto;
    private final MaterielArticlesMigration materiel;
    private final Clock clock;

    public List<RapprochementArticleDto> lister(StatutRapprochement statut, NatureRapprochement nature) {
        Criteria c = Criteria.where("statut").is(statut == null ? StatutRapprochement.A_TRAITER : statut);
        c = nature != null && NATURES.contains(nature) ? c.and("nature").is(nature) : c.and("nature").in(NATURES);
        List<Rapprochement> cas = mongoTemplate.find(new Query(c).with(Sort.by("nature", "creeLe", "id")), Rapprochement.class);
        List<String> articleIds = new ArrayList<>();
        cas.stream().filter(r -> r.getNature() != NatureRapprochement.ARTICLE_MATERIEL
                && !ArticlesFamillesMigration.RECLASSEMENT_PROPOSE.equals(r.getMotif()))
                .forEach(r -> articleIds.addAll(r.getCandidatsIds()));
        cas.stream().filter(r -> ProduitStock.COLLECTION.equals(r.getCollectionObjet())).forEach(r -> articleIds.add(r.getObjetId()));
        Map<String, ProduitStock> articles = referentiel.articles(articleIds);
        return cas.stream().map(r -> versDto(r, articles)).toList();
    }

    public RapprochementArticleDto lire(String id) {
        Rapprochement r = charger(id);
        List<String> ids = new ArrayList<>(r.getCandidatsIds());
        ids.add(r.getObjetId());
        return versDto(r, referentiel.articles(ids));
    }

    public RapprochementArticleDto decider(String id, DecisionRapprochementArticleRequest d) {
        executeur.executer(() -> {
            Rapprochement cas = charger(id);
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
                    .cibleId(d.cibleId() == null || d.cibleId().isBlank() ? null : d.cibleId().strip())
                    .motif(motif)
                    .auteurCompteId(currentUserProvider.currentUserId())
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

    /** Actions permises selon le cas, et cible valable (400). */
    private void controler(Rapprochement cas, DecisionRapprochementArticleRequest d) {
        Action a = d.action();
        switch (cas.getNature()) {
            case ARTICLE_FAMILLE -> {
                boolean reclassement = ArticlesFamillesMigration.RECLASSEMENT_PROPOSE.equals(cas.getMotif());
                exiger(a == Action.LIER || (reclassement && a == Action.IGNORER), reclassement
                        ? "Un reclassement proposé est appliqué (LIER vers une famille) ou ignoré (IGNORER)."
                        : "Un article sans famille reçoit une famille (LIER).");
                if (a == Action.LIER) {
                    exiger(d.cibleId() != null && listes.estValable(ReferentielArticleLecture.LISTE_FAMILLES,
                            d.cibleId(), listes.aujourdhui()), "Choisissez une famille de la liste (cibleId).");
                }
            }
            case ARTICLE_LEGACY -> {
                exiger(a == Action.LIER || a == Action.CREER || a == Action.IGNORER,
                        "Un produit de l'ancien catalogue se lie à un article (LIER), crée un article inactif (CREER) ou est ignoré.");
                if (a == Action.LIER) {
                    referentiel.charger(d.cibleId());
                }
            }
            case ARTICLE_MP -> {
                exiger(a == Action.LIER || a == Action.CREER,
                        "Une matière première se lie à un article (LIER) ou en crée un (CREER).");
                if (a == Action.LIER) {
                    ProduitStock article = referentiel.charger(d.cibleId());
                    exiger(ReferentielArticleLecture.FAMILLES_CHIMIE.contains(article.getFamille()),
                            "L'article choisi n'est pas une matière première ni un emballage.");
                    exiger(ReferentielArticleLecture.uniteChimie(article) != null,
                            "L'unité de l'article choisi n'est pas une unité de la Chimie.");
                    exiger(!lie(MatieresPremieresArticlesMigration.COLLECTION, d.cibleId()),
                            "L'article choisi a déjà une matière première.");
                }
            }
            case ARTICLE_PHYTO -> {
                if (PhytoArticlesMigration.UNITE_A_CONFIRMER.equals(cas.getMotif())) {
                    exiger(a == Action.CONFIRMER && unite(d.cibleId()) != null,
                            "Une unité à confirmer se confirme ou se corrige (CONFIRMER, cibleId = unité : KG, L…).");
                    return;
                }
                exiger(a == Action.LIER || a == Action.CREER,
                        "Un produit phyto se lie à un article (LIER) ou en crée un (CREER).");
                if (a == Action.LIER) {
                    ProduitStock article = referentiel.charger(d.cibleId());
                    exiger(ReferentielArticleLecture.FAMILLES_PHYTO.contains(article.getFamille()),
                            "L'article choisi n'est pas un consommable.");
                    exiger(!lie(PhytoArticlesMigration.COLLECTION, d.cibleId()),
                            "L'article choisi a déjà un produit phyto.");
                }
            }
            case ARTICLE_MATERIEL -> {
                exiger(a == Action.LIER || a == Action.CREER,
                        "Un groupe du parc se lie à un article matériel (LIER) ou en crée un (CREER).");
                if (a == Action.LIER) {
                    exiger(ReferentielArticleLecture.FAMILLE_MATERIEL.equals(referentiel.charger(d.cibleId()).getFamille()),
                            "L'article choisi n'est pas du matériel.");
                }
            }
            default -> throw new ResourceNotFoundException("Cas du catalogue introuvable : " + cas.getId());
        }
    }

    /** Application : migration rejouée (elle relit la décision de l'écran) ; la famille, ici. */
    private void appliquer(Rapprochement cas, DecisionRapprochementArticleRequest d) {
        switch (cas.getNature()) {
            case ARTICLE_FAMILLE -> {
                if (!ArticlesFamillesMigration.RECLASSEMENT_PROPOSE.equals(cas.getMotif())) {
                    familles.executer(Map.of());
                } else if (d.action() == Action.LIER) {
                    familles.appliquerReclassement(cas.getObjetId(), d.cibleId().strip());
                }
            }
            case ARTICLE_LEGACY -> legacy.executer(Map.of());
            case ARTICLE_MP -> matieres.executer(Map.of());
            case ARTICLE_PHYTO -> {
                if (PhytoArticlesMigration.UNITE_A_CONFIRMER.equals(cas.getMotif())) {
                    phyto.confirmerUnite(cas.getObjetId(), unite(d.cibleId()));
                } else {
                    phyto.executer(Map.of());
                }
            }
            case ARTICLE_MATERIEL -> materiel.executer(Map.of());
            default -> { }
        }
    }

    private boolean lie(String collection, String articleId) {
        return mongoTemplate.exists(new Query(Criteria.where("articleId").is(articleId)), collection);
    }

    private Rapprochement charger(String id) {
        Rapprochement r = mongoTemplate.findById(id, Rapprochement.class);
        if (r == null || !NATURES.contains(r.getNature())) {
            throw new ResourceNotFoundException("Cas du catalogue introuvable : " + id);
        }
        return r;
    }

    private RapprochementArticleDto versDto(Rapprochement r, Map<String, ProduitStock> articles) {
        boolean reclassement = ArticlesFamillesMigration.RECLASSEMENT_PROPOSE.equals(r.getMotif());
        List<RapprochementArticleDto.ArticleCandidat> candidats = new ArrayList<>();
        List<String> familles = List.of();
        List<RapprochementArticleDto.UniteMateriel> unites = List.of();
        if (r.getNature() == NatureRapprochement.ARTICLE_MATERIEL) {
            unites = unites(r.getCandidatsIds());
        } else if (reclassement) {
            familles = r.getCandidatsIds();
        } else {
            r.getCandidatsIds().stream().map(articles::get).filter(a -> a != null)
                    .forEach(a -> candidats.add(candidat(a)));
        }
        Rapprochement.Decision dec = r.getDecision();
        return new RapprochementArticleDto(r.getId(), r.getNature(), r.getCollectionObjet(), r.getObjetId(), r.getMotif(),
                objet(r, articles), candidats, familles, unites, r.getStatut(),
                dec == null ? null : new RapprochementArticleDto.Decision(dec.getAction(), dec.getCibleId(), dec.getMotif(),
                        dec.getAuteurNom(), dec.getLe()),
                r.getCreeLe(), r.getVersion());
    }

    private static RapprochementArticleDto.ArticleCandidat candidat(ProduitStock a) {
        return new RapprochementArticleDto.ArticleCandidat(a.getId(), a.getCode(), a.getLibelle(), a.getFamille(),
                a.getUnite() == null ? null : a.getUnite().name(), a.isActif());
    }

    /** L'objet du cas décrit par ses anciennes valeurs (lu dans sa collection). */
    private RapprochementArticleDto.ObjetArticle objet(Rapprochement r, Map<String, ProduitStock> articles) {
        switch (r.getNature()) {
            case ARTICLE_PHYTO -> {
                if (!ProduitStock.COLLECTION.equals(r.getCollectionObjet())) {
                    return objetPhyto(r);
                }
                ProduitStock a = articles.get(r.getObjetId());
                return a == null ? null : new RapprochementArticleDto.ObjetArticle(a.getCode(), a.getLibelle(),
                        a.getUnite() == null ? null : a.getUnite().name(), "Unité posée par défaut à la reprise");
            }
            case ARTICLE_FAMILLE -> {
                ProduitStock a = articles.get(r.getObjetId());
                return a == null ? null : new RapprochementArticleDto.ObjetArticle(a.getCode(), a.getLibelle(),
                        a.getUnite() == null ? null : a.getUnite().name(),
                        a.getFamille() == null ? a.getTypeProduitOrigine() : a.getFamille());
            }
            case ARTICLE_MATERIEL -> {
                String[] cle = r.getObjetId().split("\\|", 2);
                return new RapprochementArticleDto.ObjetArticle(null, cle.length > 1 ? cle[1] : null, null, cle[0]);
            }
            default -> {
                Document d = document(r.getCollectionObjet(), r.getObjetId());
                if (d == null && ArticlesLegacyMigration.SOURCE.equals(r.getCollectionObjet())) {
                    d = document(ArticlesLegacyMigration.ARCHIVE, r.getObjetId());
                }
                if (d == null) {
                    return null;
                }
                return switch (r.getNature()) {
                    case ARTICLE_LEGACY -> new RapprochementArticleDto.ObjetArticle(d.getString("codeProduit"),
                            d.getString("nomProduit"), d.getString("uniteDeMesure"), d.getString("categorie"));
                    case ARTICLE_MP -> new RapprochementArticleDto.ObjetArticle(d.getString("codeOrigine"),
                            d.getString("nomOrigine"), d.getString("uniteOrigine"), null);
                    default -> new RapprochementArticleDto.ObjetArticle(null, d.getString("nomCommercialOrigine"), null,
                            d.getString("numeroHomologation"));
                };
            }
        }
    }

    private RapprochementArticleDto.ObjetArticle objetPhyto(Rapprochement r) {
        Document d = document(r.getCollectionObjet(), r.getObjetId());
        return d == null ? null : new RapprochementArticleDto.ObjetArticle(null, d.getString("nomCommercialOrigine"), null,
                d.getString("numeroHomologation"));
    }

    private static UniteStock unite(String code) {
        if (code == null) {
            return null;
        }
        try {
            return UniteStock.valueOf(code.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Document document(String collection, String id) {
        Object cle = ObjectId.isValid(id) ? new ObjectId(id) : id;
        return mongoTemplate.getCollection(collection).find(new Document("_id", cle)).first();
    }

    private List<RapprochementArticleDto.UniteMateriel> unites(List<String> ids) {
        List<Object> cles = ids.stream().map(i -> ObjectId.isValid(i) ? (Object) new ObjectId(i) : i).toList();
        List<RapprochementArticleDto.UniteMateriel> l = new ArrayList<>();
        for (Document u : mongoTemplate.getCollection(MaterielArticlesMigration.COLLECTION)
                .find(new Document("_id", new Document("$in", cles)))) {
            Object uid = u.get("_id");
            l.add(new RapprochementArticleDto.UniteMateriel(uid instanceof ObjectId o ? o.toHexString() : String.valueOf(uid),
                    u.getString("code"), u.getString("nom"), u.getString("numeroSerie")));
        }
        return l;
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
