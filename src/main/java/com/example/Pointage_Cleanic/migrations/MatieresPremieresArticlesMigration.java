package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.productionchimie.MatierePremiereService;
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
import java.util.Map;
import java.util.Set;

/**
 * Matières premières rattachées aux articles (lot 1 / 1e, conception §3.3, E6), ChangeUnit 0043,
 * transactionnelle et rejouable. Le solde chimie {@code quantiteEnStock} n'est jamais touché.
 *
 * <p>Avant la transaction ({@link #preparer()}, {@code @BeforeExecution}) : l'index
 * {@code code_unique} de la matière première (unique, sans filtre partiel) est supprimé, sans quoi
 * deux matières premières sans {@code code} se heurteraient.
 *
 * <p>Pour chaque matière première sans {@code articleId} :
 * <ol>
 *   <li>{@code code}, {@code nom} et {@code unite} passent en {@code *Origine} (ils sont désormais
 *       lus dans l'article), qu'elle soit rattachée ou non ;</li>
 *   <li>décision du fichier {@code 0043-matieres-premieres-articles.csv} (par id) ou de l'écran :
 *       {@code LIER} (à l'article désigné) ou {@code CREER} ; {@code IGNORER} n'est pas admis (une
 *       matière première a toujours un article) ;</li>
 *   <li>règle sûre : code normalisé, sinon libellé normalisé, désignant <b>un seul</b> article, de
 *       famille matières premières ou emballages, de <b>même unité</b>, sans autre matière
 *       première : lien ;</li>
 *   <li>aucun article : création (famille MATIERES_PREMIERES, code et libellé de la matière
 *       première, même unité, actif comme elle) ;</li>
 *   <li>sinon cas en attente : {@code UNITE_DIVERGENTE}, {@code CONFLIT_CODE} (le code et le
 *       libellé désignent deux articles différents, l'article est d'une autre famille ou a déjà
 *       une matière première), {@code ARTICLE_AMBIGU}.</li>
 * </ol>
 * Rapport : identifiants et comptages seulement.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MatieresPremieresArticlesMigration {

    public static final String ID = "0043-matieres-premieres-articles";
    public static final String COLLECTION = "production_chimie_matieres_premieres";
    public static final String INDEX_SUPPRIME = "code_unique";
    public static final String UNITE_DIVERGENTE = "UNITE_DIVERGENTE";
    public static final String CONFLIT_CODE = "CONFLIT_CODE";
    public static final String ARTICLE_AMBIGU = "ARTICLE_AMBIGU";
    static final String FAMILLE_CREATION = "MATIERES_PREMIERES";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;
    private final RepriseTiers reprise;

    /** Hors transaction : suppression de l'index {@code code_unique} s'il existe. */
    public void preparer() {
        if (!mongoTemplate.collectionExists(COLLECTION)) {
            return;
        }
        MongoCollection<Document> mp = mongoTemplate.getCollection(COLLECTION);
        for (Document index : mp.listIndexes()) {
            if (INDEX_SUPPRIME.equals(index.getString("name"))) {
                mp.dropIndex(INDEX_SUPPRIME);
                log.info("{} : index {}.{} supprimé", ID, COLLECTION, INDEX_SUPPRIME);
            }
        }
    }

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        MongoCollection<Document> matieres = mongoTemplate.getCollection(COLLECTION);
        Index index = new Index(mongoTemplate.getCollection(ProduitStock.COLLECTION).find().into(new ArrayList<>()),
                matieres.find(new Document("articleId", new Document("$type", "string"))).into(new ArrayList<>()));
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Document mp : matieres.find(new Document("articleId", new Document("$not", new Document("$type", "string"))))
                .into(new ArrayList<>())) {
            traiter(matieres, mp, index, fichier, c);
        }
        long versions = matieres.updateMany(new Document("version", new Document("$exists", false)),
                new Document("$set", new Document("version", 0L))).getModifiedCount();
        if (versions > 0) {
            c.ajouter("versionsPosees", (int) versions);
        }
        if (c.comptages().isEmpty() && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; en attente {}", ID, c.comptages(), c.parMotif());
    }

    private void traiter(MongoCollection<Document> matieres, Document mp, Index index,
                         Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        String id = idTexte(mp);
        String code = valeur(mp, "code");
        String nom = valeur(mp, "nom");
        String unite = valeur(mp, "unite");
        c.compter("lues");
        if (mp.containsKey("code") || mp.containsKey("nom") || mp.containsKey("unite")) {
            matieres.updateOne(new Document("_id", mp.get("_id")), new Document("$set",
                    new Document("codeOrigine", code).append("nomOrigine", nom).append("uniteOrigine", unite))
                    .append("$unset", new Document("code", "").append("nom", "").append("unite", "")));
            c.compter("originesGardees");
        }

        DecisionsMigration.Decision d = fichier.get(id);
        String action = d != null ? d.action().name() : null;
        String cible = d != null ? d.idCible() : null;
        if (d == null) {
            Rapprochement.Decision ecran = attente.decision(NatureRapprochement.ARTICLE_MP, COLLECTION, id);
            if (ecran != null) {
                action = ecran.getAction();
                cible = ecran.getCibleId();
            }
        }
        if (Action.IGNORER.name().equals(action)) {
            throw new IllegalStateException(ID + " : IGNORER n'est pas admis pour la matière première " + id
                    + " (une matière première a toujours un article : LIER ou CREER)");
        }
        if (Action.CREER.name().equals(action)) {
            Document cree = creer(mp, code, nom, unite, index, c);
            lier(matieres, mp, cree, index);
            c.compter("creesSurDecision");
            clore(id, "CREER", idTexte(cree));
            return;
        }
        if (Action.LIER.name().equals(action)) {
            Document article = cible == null ? null : index.parId.get(cible);
            if (article == null) {
                rejeter(id, "DECISION_ARTICLE_INCONNU", List.of(), c);
                return;
            }
            if (index.articlesLies.contains(cible)) {
                rejeter(id, CONFLIT_CODE, List.of(cible), c);
                return;
            }
            lier(matieres, mp, article, index);
            c.compter("liesSurDecision");
            clore(id, "LIER", cible);
            return;
        }

        List<Document> parCode = index.parCode.getOrDefault(Normalisation.texte(code), List.of());
        List<Document> parLibelle = index.parLibelle.getOrDefault(Normalisation.texte(nom), List.of());
        if (Normalisation.texte(code).isEmpty()) {
            parCode = List.of();
        }
        if (Normalisation.texte(nom).isEmpty()) {
            parLibelle = List.of();
        }
        List<Document> candidats = parCode.isEmpty() ? parLibelle : parCode;
        if (candidats.isEmpty()) {
            Document cree = creer(mp, code, nom, unite, index, c);
            lier(matieres, mp, cree, index);
            c.compter("crees");
            clore(id, "CREER", idTexte(cree));
            return;
        }
        if (candidats.size() > 1) {
            rejeter(id, ARTICLE_AMBIGU, ids(candidats), c);
            return;
        }
        Document article = candidats.get(0);
        boolean libelleAilleurs = !parCode.isEmpty() && !parLibelle.isEmpty() && !parLibelle.contains(article);
        if (libelleAilleurs || !MatierePremiereService.FAMILLES.contains(article.getString("famille"))
                || index.articlesLies.contains(idTexte(article))) {
            List<String> cands = new ArrayList<>(ids(List.of(article)));
            if (libelleAilleurs) {
                cands.addAll(ids(parLibelle));
            }
            rejeter(id, CONFLIT_CODE, cands, c);
            return;
        }
        if (unite == null || !unite.equals(article.getString("unite"))) {
            rejeter(id, UNITE_DIVERGENTE, ids(List.of(article)), c);
            return;
        }
        lier(matieres, mp, article, index);
        c.compter(parCode.isEmpty() ? "liesParLibelle" : "liesParCode");
        clore(id, "LIER", idTexte(article));
    }

    /** Valeur actuelle, ou celle déjà gardée en {@code *Origine} (rejeu). */
    private static String valeur(Document mp, String champ) {
        Object v = mp.containsKey(champ) ? mp.get(champ) : mp.get(champ + "Origine");
        return v == null ? null : String.valueOf(v);
    }

    private void lier(MongoCollection<Document> matieres, Document mp, Document article, Index index) {
        matieres.updateOne(new Document("_id", mp.get("_id")),
                new Document("$set", new Document("articleId", idTexte(article))));
        index.articlesLies.add(idTexte(article));
    }

    private Document creer(Document mp, String code, String nom, String unite, Index index, RapportMigration.Contenu c) {
        String codeArticle = code == null || code.isBlank() || index.parCode.containsKey(Normalisation.texte(code))
                ? "MP-" + idTexte(mp) : code.strip();
        String uniteArticle = unite;
        if (uniteArticle == null) {
            uniteArticle = "PIECE";
            c.compter("uniteParDefaut");
        }
        Date maintenant = Date.from(clock.instant());
        Document article = new Document("_id", new ObjectId())
                .append("code", codeArticle)
                .append("libelle", nom == null || nom.isBlank() ? codeArticle : nom.strip())
                .append("famille", FAMILLE_CREATION)
                .append("nature", NatureArticle.CONSOMMABLE.name())
                .append("unite", uniteArticle)
                .append("seuilAlerte", 0.0)
                .append("prixUnitaire", 0L)
                .append("suiviParLot", false)
                .append("actif", mp.getBoolean("actif", false))
                .append("idsHistoriques", List.of(COLLECTION + ":" + idTexte(mp)))
                .append("createdAt", maintenant)
                .append("updatedAt", maintenant)
                .append("version", 0L);
        if (!mp.getBoolean("actif", false)) {
            article.append("motifDesactivation", "Matière première inactive reprise (" + ID + ")");
        }
        reprise.fournisseurPourArticle(mp, article);
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(article);
        index.ajouter(article);
        return article;
    }

    private void rejeter(String id, String motif, List<String> candidats, RapportMigration.Contenu c) {
        c.rejeter(new RapportMigration.Rejet(COLLECTION, id, motif, candidats));
        attente.signaler(NatureRapprochement.ARTICLE_MP, ID, COLLECTION, id, motif, candidats);
    }

    private void clore(String id, String action, String cible) {
        attente.clore(NatureRapprochement.ARTICLE_MP, COLLECTION, id, Rapprochement.Decision.builder()
                .action(action).cibleId(cible).motif("Migration " + ID).le(clock.instant()).build());
    }

    private static List<String> ids(List<Document> docs) {
        return docs.stream().map(MatieresPremieresArticlesMigration::idTexte).toList();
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

        Index(List<Document> articles, List<Document> matieresLiees) {
            articles.forEach(this::ajouter);
            matieresLiees.forEach(m -> articlesLies.add(m.getString("articleId")));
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
