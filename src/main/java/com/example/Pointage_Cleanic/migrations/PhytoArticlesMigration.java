package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.terrain.PhytosanitaireService;
import com.mongodb.client.MongoCollection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Produits phytosanitaires rattachés aux articles (lot 1 / 1e, conception §3.3), ChangeUnit 0044,
 * transactionnelle et rejouable.
 *
 * <p>Pour chaque produit sans {@code articleId} :
 * <ol>
 *   <li>{@code nomCommercial} passe en {@code nomCommercialOrigine} (le nom est désormais le libellé
 *       de l'article), rattaché ou non ;</li>
 *   <li>décision du fichier {@code 0044-phyto-articles.csv} (par id) ou de l'écran : {@code LIER}
 *       ou {@code CREER} ; {@code IGNORER} n'est pas admis ;</li>
 *   <li>règle sûre : nom commercial normalisé = libellé normalisé d'<b>un seul</b> article, de
 *       famille CONSOMMABLES, sans autre produit phyto : lien ;</li>
 *   <li>aucun article : création (Q-e3) : famille CONSOMMABLES, code {@code PHY-} + numéro
 *       d'homologation normalisé (sinon {@code PHY-} + id), unité {@code L} par défaut (le produit
 *       phyto n'avait pas d'unité, à revoir au catalogue), actif comme le produit ;</li>
 *   <li>sinon cas en attente : {@code CONFLIT_CODE} (article d'une autre famille, déjà lié, ou code
 *       {@code PHY-…} déjà pris), {@code ARTICLE_AMBIGU}.</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PhytoArticlesMigration {

    public static final String ID = "0044-phyto-articles";
    public static final String COLLECTION = "produits_phyto";
    public static final String CONFLIT_CODE = "CONFLIT_CODE";
    public static final String ARTICLE_AMBIGU = "ARTICLE_AMBIGU";
    static final String FAMILLE_CREATION = "CONSOMMABLES";
    static final String UNITE_CREATION = "L";
    /**
     * Article créé par la reprise avec l'unité L par défaut (ajustement du 15/12) : cas non bloquant,
     * rangé sous l'article ({@code collectionObjet = articles}), à confirmer ou corriger à l'écran.
     */
    public static final String UNITE_A_CONFIRMER = "UNITE_A_CONFIRMER";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;
    private final RepriseTiers reprise;

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        MongoCollection<Document> produits = mongoTemplate.getCollection(COLLECTION);
        Index index = new Index(mongoTemplate.getCollection(ProduitStock.COLLECTION).find().into(new ArrayList<>()),
                produits.find(new Document("articleId", new Document("$type", "string"))).into(new ArrayList<>()));
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Document p : produits.find(new Document("articleId", new Document("$not", new Document("$type", "string"))))
                .into(new ArrayList<>())) {
            traiter(produits, p, index, fichier, c);
        }
        if (c.comptages().isEmpty() && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; en attente {}", ID, c.comptages(), c.parMotif());
    }

    private void traiter(MongoCollection<Document> produits, Document p, Index index,
                         Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        String id = idTexte(p);
        String nom = p.containsKey("nomCommercial") ? p.getString("nomCommercial") : p.getString("nomCommercialOrigine");
        c.compter("lus");
        if (p.containsKey("nomCommercial")) {
            produits.updateOne(new Document("_id", p.get("_id")), new Document("$set",
                    new Document("nomCommercialOrigine", nom)).append("$unset", new Document("nomCommercial", "")));
            c.compter("originesGardees");
        }

        DecisionsMigration.Decision d = fichier.get(id);
        String action = d != null ? d.action().name() : null;
        String cible = d != null ? d.idCible() : null;
        if (d == null) {
            Rapprochement.Decision ecran = attente.decision(NatureRapprochement.ARTICLE_PHYTO, COLLECTION, id);
            if (ecran != null) {
                action = ecran.getAction();
                cible = ecran.getCibleId();
            }
        }
        if (Action.IGNORER.name().equals(action)) {
            throw new IllegalStateException(ID + " : IGNORER n'est pas admis pour le produit phyto " + id
                    + " (un produit phyto a toujours un article : LIER ou CREER)");
        }
        if (Action.CREER.name().equals(action)) {
            String code = codeCreation(p);
            if (index.parCode.containsKey(Normalisation.texte(code))) {
                code = "PHY-" + id;
            }
            Document cree = creer(p, code, nom, index, c);
            lier(produits, p, cree, index);
            c.compter("creesSurDecision");
            clore(id, "CREER", idTexte(cree));
            return;
        }
        if (Action.LIER.name().equals(action)) {
            Document article = cible == null ? null : index.parId.get(cible);
            if (article == null || index.articlesLies.contains(cible)) {
                rejeter(id, article == null ? "DECISION_ARTICLE_INCONNU" : CONFLIT_CODE,
                        cible == null ? List.of() : List.of(cible), c);
                return;
            }
            lier(produits, p, article, index);
            c.compter("liesSurDecision");
            clore(id, "LIER", cible);
            return;
        }

        List<Document> candidats = Normalisation.texte(nom).isEmpty()
                ? List.of() : index.parLibelle.getOrDefault(Normalisation.texte(nom), List.of());
        if (candidats.size() > 1) {
            rejeter(id, ARTICLE_AMBIGU, ids(candidats), c);
            return;
        }
        if (candidats.size() == 1) {
            Document article = candidats.get(0);
            if (!PhytosanitaireService.FAMILLES_PHYTO.contains(article.getString("famille"))
                    || index.articlesLies.contains(idTexte(article))) {
                rejeter(id, CONFLIT_CODE, ids(candidats), c);
                return;
            }
            lier(produits, p, article, index);
            c.compter("liesParLibelle");
            clore(id, "LIER", idTexte(article));
            return;
        }
        String code = codeCreation(p);
        List<Document> pris = index.parCode.getOrDefault(Normalisation.texte(code), List.of());
        if (!pris.isEmpty()) {
            rejeter(id, CONFLIT_CODE, ids(pris), c);
            return;
        }
        Document cree = creer(p, code, nom, index, c);
        lier(produits, p, cree, index);
        c.compter("crees");
        clore(id, "CREER", idTexte(cree));
    }

    /** {@code PHY-} + numéro d'homologation normalisé (majuscules, chiffres, tirets), sinon {@code PHY-} + id. */
    static String codeCreation(Document p) {
        String homologation = p.getString("numeroHomologation");
        String n = homologation == null ? "" : homologation.strip().toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        return "PHY-" + (n.isEmpty() ? idTexte(p) : n);
    }

    private void lier(MongoCollection<Document> produits, Document p, Document article, Index index) {
        produits.updateOne(new Document("_id", p.get("_id")),
                new Document("$set", new Document("articleId", idTexte(article))));
        index.articlesLies.add(idTexte(article));
    }

    private Document creer(Document p, String code, String nom, Index index, RapportMigration.Contenu c) {
        Date maintenant = Date.from(clock.instant());
        boolean actif = p.getBoolean("actif", false);
        Document article = new Document("_id", new ObjectId())
                .append("code", code)
                .append("libelle", nom == null || nom.isBlank() ? code : nom.strip())
                .append("famille", FAMILLE_CREATION)
                .append("nature", NatureArticle.CONSOMMABLE.name())
                .append("unite", UNITE_CREATION)
                .append("seuilAlerte", 0.0)
                .append("prixUnitaire", 0L)
                .append("suiviParLot", false)
                .append("actif", actif)
                .append("idsHistoriques", List.of(COLLECTION + ":" + idTexte(p)))
                .append("createdAt", maintenant)
                .append("updatedAt", maintenant)
                .append("version", 0L);
        if (!actif) {
            article.append("motifDesactivation", "Produit phyto inactif repris (" + ID + ")");
        }
        reprise.fournisseurPourArticle(p, article);
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(article);
        index.ajouter(article);
        c.compter("uniteParDefaut");
        attente.signaler(NatureRapprochement.ARTICLE_PHYTO, ID, ProduitStock.COLLECTION, idTexte(article),
                UNITE_A_CONFIRMER, List.of(idTexte(p)));
        return article;
    }

    /**
     * Unité d'un article créé par la reprise, confirmée ou corrigée à l'écran « Cas à trancher ».
     * Refusée (409) si l'article a déjà un mouvement de stock, qui en a copié l'unité.
     */
    public void confirmerUnite(String articleId, UniteStock unite) {
        Object cle = ObjectId.isValid(articleId) ? new ObjectId(articleId) : articleId;
        Document article = mongoTemplate.getCollection(ProduitStock.COLLECTION).find(new Document("_id", cle)).first();
        if (article == null) {
            throw new IllegalArgumentException("Article introuvable : " + articleId);
        }
        if (unite.name().equals(article.getString("unite"))) {
            return;
        }
        if (mongoTemplate.getCollection("stockv2_mouvements").countDocuments(new Document("produitId", articleId)) > 0) {
            throw new StockConflitException("L'article " + article.getString("code")
                    + " a déjà des mouvements de stock : son unité ne se corrige plus ici.");
        }
        mongoTemplate.getCollection(ProduitStock.COLLECTION).updateOne(new Document("_id", cle),
                new Document("$set", new Document("unite", unite.name())).append("$inc", new Document("version", 1L)));
    }

    private void rejeter(String id, String motif, List<String> candidats, RapportMigration.Contenu c) {
        c.rejeter(new RapportMigration.Rejet(COLLECTION, id, motif, candidats));
        attente.signaler(NatureRapprochement.ARTICLE_PHYTO, ID, COLLECTION, id, motif, candidats);
    }

    private void clore(String id, String action, String cible) {
        attente.clore(NatureRapprochement.ARTICLE_PHYTO, COLLECTION, id, Rapprochement.Decision.builder()
                .action(action).cibleId(cible).motif("Migration " + ID).le(clock.instant()).build());
    }

    private static List<String> ids(List<Document> docs) {
        return docs.stream().map(PhytoArticlesMigration::idTexte).toList();
    }

    private static String idTexte(Document d) {
        Object id = d.get("_id");
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }

    /** Articles et liens existants indexés en mémoire (une seule lecture). */
    private static final class Index {
        final Map<String, Document> parId = new HashMap<>();
        final Map<String, List<Document>> parCode = new HashMap<>();
        final Map<String, List<Document>> parLibelle = new HashMap<>();
        final Set<String> articlesLies = new HashSet<>();

        Index(List<Document> articles, List<Document> produitsLies) {
            articles.forEach(this::ajouter);
            produitsLies.forEach(p -> articlesLies.add(p.getString("articleId")));
        }

        void ajouter(Document a) {
            parId.put(idTexte(a), a);
            String code = Normalisation.texte(a.getString("code"));
            if (!code.isEmpty()) {
                parCode.computeIfAbsent(code, k -> new ArrayList<>()).add(a);
            }
            String libelle = Normalisation.texte(a.getString("libelle"));
            if (!libelle.isEmpty()) {
                parLibelle.computeIfAbsent(libelle, k -> new ArrayList<>()).add(a);
            }
        }
    }
}
