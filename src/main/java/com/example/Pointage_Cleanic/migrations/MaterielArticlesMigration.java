package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.terrain.MaterielService;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parc matériel rattaché aux articles (lot 1 / 1e, conception §3.3.5, écart E1), ChangeUnit 0045,
 * transactionnelle et rejouable. <b>Rien d'automatique</b> : les unités sans article sont regroupées
 * par type + nom normalisés ({@link #cleGroupe}), un cas {@code MATERIEL_A_REGROUPER} par groupe
 * (candidats = unités du groupe), et l'{@code articleId} n'est posé que sur décision, pour tout le
 * groupe, par le fichier {@code 0045-materiel-articles.csv} (clé du groupe) ou par l'écran :
 * <ul>
 *   <li>{@code CREER} : un article MATERIEL (nature DURABLE, durée de vie à compléter) ; code donné
 *       par la décision ({@code idCible}), sinon {@code MAT-} + type (suffixé s'il est pris) ;
 *       libellé = nom du groupe (Q-e3) ;</li>
 *   <li>{@code LIER} : à l'article désigné, de famille MATERIEL (sinon le cas reste ouvert) ;</li>
 *   <li>{@code IGNORER} n'est pas admis (une unité a toujours un article).</li>
 * </ul>
 * Une unité sans décision reste utilisable ; seule la modification de sa fiche est refusée (422
 * {@code ARTICLE_REQUIS}). Rapport : identifiants et comptages seulement.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MaterielArticlesMigration {

    public static final String ID = "0045-materiel-articles";
    public static final String COLLECTION = "terrain_materiel";
    public static final String A_REGROUPER = "MATERIEL_A_REGROUPER";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        MongoCollection<Document> parc = mongoTemplate.getCollection(COLLECTION);
        Map<String, List<Document>> groupes = new LinkedHashMap<>();
        for (Document u : parc.find(new Document("articleId", new Document("$not", new Document("$type", "string"))))) {
            groupes.computeIfAbsent(cleGroupe(u.getString("type"), u.getString("nom")), k -> new ArrayList<>()).add(u);
        }
        if (groupes.isEmpty()) {
            return;
        }
        List<Document> articles = mongoTemplate.getCollection(ProduitStock.COLLECTION).find().into(new ArrayList<>());
        Set<String> codes = new HashSet<>();
        articles.forEach(a -> codes.add(Normalisation.texte(a.getString("code"))));
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Map.Entry<String, List<Document>> g : groupes.entrySet()) {
            traiter(parc, g.getKey(), g.getValue(), articles, codes, fichier, c);
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; en attente {}", ID, c.comptages(), c.parMotif());
    }

    /** Clé d'un groupe : {@code TYPE|nom normalisé}. */
    public static String cleGroupe(String type, String nom) {
        return (type == null ? "SANS_TYPE" : type) + "|" + Normalisation.texte(nom);
    }

    private void traiter(MongoCollection<Document> parc, String cle, List<Document> unites, List<Document> articles,
                         Set<String> codes, Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        c.compter("groupes");
        c.ajouter("unitesSansArticle", unites.size());
        DecisionsMigration.Decision d = fichier.get(cle);
        String action = d != null ? d.action().name() : null;
        String cible = d != null ? d.idCible() : null;
        if (d == null) {
            Rapprochement.Decision ecran = attente.decision(NatureRapprochement.ARTICLE_MATERIEL, COLLECTION, cle);
            if (ecran != null) {
                action = ecran.getAction();
                cible = ecran.getCibleId();
            }
        }
        if (Action.IGNORER.name().equals(action)) {
            throw new IllegalStateException(ID + " : IGNORER n'est pas admis pour le groupe " + cle
                    + " (une unité de matériel a toujours un article : LIER ou CREER)");
        }
        String articleId = null;
        if (Action.CREER.name().equals(action)) {
            articleId = creer(unites.get(0), cible, codes);
            c.compter("articlesCrees");
        } else if (Action.LIER.name().equals(action)) {
            String voulu = cible;
            Document article = articles.stream().filter(a -> idTexte(a).equals(voulu)).findFirst().orElse(null);
            if (article != null && MaterielService.FAMILLE_MATERIEL.equals(article.getString("famille"))) {
                articleId = voulu;
                c.compter("groupesLies");
            }
        }
        List<String> ids = unites.stream().map(MaterielArticlesMigration::idTexte).toList();
        if (articleId == null) {
            c.rejeter(new RapportMigration.Rejet(COLLECTION, cle, A_REGROUPER, ids));
            attente.signaler(NatureRapprochement.ARTICLE_MATERIEL, ID, COLLECTION, cle, A_REGROUPER, ids);
            return;
        }
        List<Object> brutes = unites.stream().map(u -> u.get("_id")).toList();
        parc.updateMany(new Document("_id", new Document("$in", brutes)),
                new Document("$set", new Document("articleId", articleId)));
        c.ajouter("unitesRattachees", unites.size());
        attente.clore(NatureRapprochement.ARTICLE_MATERIEL, COLLECTION, cle, Rapprochement.Decision.builder()
                .action(action).cibleId(articleId).motif("Migration " + ID).le(clock.instant()).build());
    }

    private String creer(Document unite, String codeVoulu, Set<String> codes) {
        String type = unite.getString("type") == null ? "DIVERS" : unite.getString("type");
        String base = codeVoulu == null || codeVoulu.isBlank() ? "MAT-" + type : codeVoulu.strip();
        String code = base;
        for (int i = 2; codes.contains(Normalisation.texte(code)); i++) {
            code = base + "-" + i;
        }
        codes.add(Normalisation.texte(code));
        String nom = unite.getString("nom");
        Date maintenant = Date.from(clock.instant());
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", id)
                .append("code", code)
                .append("libelle", nom == null || nom.isBlank() ? code : nom.strip())
                .append("famille", MaterielService.FAMILLE_MATERIEL)
                .append("nature", NatureArticle.DURABLE.name())
                .append("unite", "PIECE")
                .append("seuilAlerte", 0.0)
                .append("prixUnitaire", 0L)
                .append("suiviParLot", false)
                .append("actif", true)
                .append("remarque", "Créé par la reprise du parc (" + ID + ") : durée de vie à compléter")
                .append("createdAt", maintenant)
                .append("updatedAt", maintenant)
                .append("version", 0L));
        return id.toHexString();
    }

    private static String idTexte(Document d) {
        Object id = d.get("_id");
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }
}
