package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ancien catalogue {@code produits} rapproché des articles (lot 1 / 1e, conception §3.3),
 * ChangeUnit 0041, transactionnelle et rejouable. Le code de cette collection n'a plus aucun
 * appelant : ses documents ne sont gardés que comme {@code idsHistoriques} d'un article, puis la
 * collection est archivée par la 0042.
 *
 * <p>Pour chaque produit (clé {@code produits:<id>}) :
 * <ol>
 *   <li>déjà rapproché ({@code idsHistoriques} d'un article) : rien ;</li>
 *   <li>décision du fichier {@code 0041-articles-legacy.csv} (par id du produit) ou de l'écran :
 *       {@code LIER} (à l'article désigné), {@code CREER} (article <b>inactif</b>, famille
 *       CONSOMMABLES, à compléter avant réactivation), {@code IGNORER} ;</li>
 *   <li>règle sûre : code normalisé, sinon libellé normalisé, désignant <b>un seul</b> article ;</li>
 *   <li>plusieurs candidats : {@code ARTICLE_LEGACY_AMBIGU} ; aucun : {@code ARTICLE_LEGACY_ORPHELIN}.</li>
 * </ol>
 * Un lien n'ajoute que la clé à {@code idsHistoriques} : rien n'est recopié de l'ancien produit (le
 * catalogue Stock fait foi). Rapport : identifiants et comptages seulement.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArticlesLegacyMigration {

    public static final String ID = "0041-articles-legacy";
    public static final String SOURCE = "produits";
    /** Archive posée par la 0042 ({@link ArchivageProduitsLegacyMigration}). */
    public static final String ARCHIVE = "archive_produits";
    public static final String ORPHELIN = "ARTICLE_LEGACY_ORPHELIN";
    public static final String AMBIGU = "ARTICLE_LEGACY_AMBIGU";
    static final String FAMILLE_CREATION = "CONSOMMABLES";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    public void executer() {
        executer(decisions.charger(ID));
    }

    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        String lue = source();
        if (lue == null) {
            return;
        }
        Index index = new Index(mongoTemplate.findAll(Document.class, ProduitStock.COLLECTION));
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Document doc : mongoTemplate.findAll(Document.class, lue)) {
            traiter(doc, index, fichier, c);
        }
        if (!c.comptages().containsKey("lies") && !c.comptages().containsKey("crees") && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }

    /** La source, ou son archive (0042) : une décision prise après le basculement s'applique en rejouant. */
    private String source() {
        if (mongoTemplate.exists(new Query(), SOURCE)) {
            return SOURCE;
        }
        return mongoTemplate.exists(new Query(), ARCHIVE) ? ARCHIVE : null;
    }

    private void traiter(Document doc, Index index, Map<String, DecisionsMigration.Decision> fichier,
                         RapportMigration.Contenu c) {
        String id = String.valueOf(doc.get("_id"));
        String cle = SOURCE + ":" + id;
        c.compter("lus");
        if (index.parHistorique.containsKey(cle)) {
            c.compter("dejaRapproches");
            return;
        }

        DecisionsMigration.Decision d = fichier.get(id);
        String action = d != null ? d.action().name() : null;
        String cible = d != null ? d.idCible() : null;
        if (d == null) {
            Rapprochement.Decision ecran = attente.decision(NatureRapprochement.ARTICLE_LEGACY, SOURCE, id);
            if (ecran != null) {
                action = ecran.getAction();
                cible = ecran.getCibleId();
            }
        }
        if (Action.IGNORER.name().equals(action)) {
            c.compter("ignores");
            clore(id, "IGNORER", null);
            return;
        }
        if (Action.CREER.name().equals(action)) {
            String cree = creer(doc, cle, index, c);
            c.compter("crees");
            clore(id, "CREER", cree);
            return;
        }
        if (Action.LIER.name().equals(action)) {
            Document article = cible == null ? null : index.parId.get(cible);
            if (article != null) {
                lier(article, cle, index, c);
                clore(id, "LIER", cible);
            } else {
                rejeter(id, "DECISION_ARTICLE_INCONNU", List.of(), c);
            }
            return;
        }

        List<Document> parCode = index.parCode.getOrDefault(Normalisation.texte(doc.getString("codeProduit")), List.of());
        List<Document> candidats = parCode.isEmpty()
                ? index.parLibelle.getOrDefault(Normalisation.texte(doc.getString("nomProduit")), List.of())
                : parCode;
        if (Normalisation.texte(doc.getString("codeProduit")).isEmpty() && Normalisation.texte(doc.getString("nomProduit")).isEmpty()) {
            candidats = List.of();
        }
        if (candidats.size() == 1) {
            Document article = candidats.get(0);
            lier(article, cle, index, c);
            c.compter(parCode.isEmpty() ? "liesParLibelle" : "liesParCode");
            clore(id, "LIER", idTexte(article));
            return;
        }
        rejeter(id, candidats.isEmpty() ? ORPHELIN : AMBIGU, candidats.stream().map(ArticlesLegacyMigration::idTexte).toList(), c);
    }

    private void lier(Document article, String cle, Index index, RapportMigration.Contenu c) {
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(article.get("_id"))),
                new Update().addToSet("idsHistoriques", cle), ProduitStock.COLLECTION);
        index.parHistorique.put(cle, article);
        c.compter("lies");
    }

    private String creer(Document legacy, String cle, Index index, RapportMigration.Contenu c) {
        ObjectId id = new ObjectId();
        String code = legacy.getString("codeProduit");
        if (code == null || code.isBlank() || index.parCode.containsKey(Normalisation.texte(code))) {
            code = "LEG-" + legacy.get("_id");
        }
        String libelle = legacy.getString("nomProduit");
        UniteStock unite = unite(legacy.getString("uniteDeMesure"));
        if (unite == null) {
            unite = UniteStock.PIECE;
            c.compter("uniteParDefaut");
        }
        Document article = new Document("_id", id)
                .append("code", code.strip())
                .append("libelle", libelle == null || libelle.isBlank() ? code.strip() : libelle.strip())
                .append("famille", FAMILLE_CREATION)
                .append("nature", NatureArticle.CONSOMMABLE.name())
                .append("unite", unite.name())
                .append("seuilAlerte", 0.0)
                .append("prixUnitaire", 0L)
                .append("suiviParLot", false)
                .append("actif", false)
                .append("motifDesactivation", "Repris de l'ancien catalogue (" + ID + ") : à compléter avant réactivation")
                .append("idsHistoriques", List.of(cle))
                .append("version", 0L);
        mongoTemplate.insert(article, ProduitStock.COLLECTION);
        index.ajouter(article);
        index.parHistorique.put(cle, article);
        return id.toHexString();
    }

    /** Unité libre de l'ancien catalogue ramenée à {@link UniteStock}, sinon {@code null}. */
    static UniteStock unite(String libre) {
        return switch (Normalisation.texte(libre)) {
            case "kg", "kilo", "kilogramme", "kilogrammes" -> UniteStock.KG;
            case "g", "gramme", "grammes" -> UniteStock.G;
            case "l", "litre", "litres" -> UniteStock.L;
            case "ml", "millilitre", "millilitres" -> UniteStock.ML;
            case "piece", "pieces", "pc", "pcs", "unite", "unites", "u" -> UniteStock.PIECE;
            case "m2" -> UniteStock.M2;
            case "m3" -> UniteStock.M3;
            case "m", "metre", "metres" -> UniteStock.METRE;
            case "carton", "cartons" -> UniteStock.CARTON;
            case "lot", "lots" -> UniteStock.LOT;
            default -> null;
        };
    }

    private void rejeter(String id, String motif, List<String> candidats, RapportMigration.Contenu c) {
        c.rejeter(new RapportMigration.Rejet(SOURCE, id, motif, candidats));
        attente.signaler(NatureRapprochement.ARTICLE_LEGACY, ID, SOURCE, id, motif, candidats);
    }

    private void clore(String id, String action, String cible) {
        attente.clore(NatureRapprochement.ARTICLE_LEGACY, SOURCE, id, Rapprochement.Decision.builder()
                .action(action).cibleId(cible).motif("Migration " + ID).le(clock.instant()).build());
    }

    private static String idTexte(Document d) {
        Object id = d.get("_id");
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }

    /** Articles indexés en mémoire (une seule lecture). */
    private static final class Index {
        final Map<String, Document> parId = new HashMap<>();
        final Map<String, List<Document>> parCode = new HashMap<>();
        final Map<String, List<Document>> parLibelle = new HashMap<>();
        final Map<String, Document> parHistorique = new HashMap<>();

        Index(List<Document> articles) {
            articles.forEach(this::ajouter);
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
            Object historiques = a.get("idsHistoriques");
            if (historiques instanceof List<?> l) {
                l.forEach(h -> parHistorique.put(String.valueOf(h), a));
            }
        }
    }
}
