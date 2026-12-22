package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.RepriseTiers.Source;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import com.mongodb.client.MongoCollection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Date;
import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * Reprise des fournisseurs (lot 1 / 1f, conception §3.4), ChangeUnit 0050, transactionnelle et
 * rejouable.
 *
 * <p>D'abord les extensions de l'article (matières premières, produits phyto), qui n'ont plus de
 * fournisseur propre depuis B6 :
 * <ol>
 *   <li>leur texte ({@code fournisseur}, ou {@code fournisseurOrigine} au rejeu) est repris sur
 *       l'article qui n'a pas de fournisseur principal ; s'ils divergent, l'article garde le sien :
 *       cas {@code FOURNISSEUR_DIVERGENT} non bloquant (nature {@code FOURNISSEUR_TEXTE}, objet = l'article) ;</li>
 *   <li>{@code fournisseur} est renommé {@code fournisseurOrigine}, sans écraser un
 *       {@code fournisseurOrigine} déjà présent (le champ {@code fournisseur} est alors retiré).</li>
 * </ol>
 * Puis la reprise ({@link RepriseTiers}) : {@code stockv2_bons_entree.fournisseur} →
 * {@code fournisseurId} (texte gardé en instantané), {@code articles.fournisseurPrincipal} →
 * {@code fournisseurPrincipalId} (raison sociale de la fiche), {@code production_chimie_mouvements_stock.fournisseur}
 * → {@code fournisseurId} (instantané) ; les textes des extensions nourrissent les fiches.
 * Cas {@code TIERS_PROCHE} tranchés à l'écran des Finances ou par {@code 0050-fournisseurs-reprise.csv}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FournisseursRepriseMigration {

    public static final String ID = "0050-fournisseurs-reprise";
    public static final String FOURNISSEUR_DIVERGENT = "FOURNISSEUR_DIVERGENT";
    public static final String MATIERES_PREMIERES = "production_chimie_matieres_premieres";
    public static final String PHYTO = "produits_phyto";

    public static final RepriseTiers.Config CONFIG = new RepriseTiers.Config(ID, Fournisseur.COLLECTION, CodesTiers.FOURNISSEUR,
            NatureRapprochement.FOURNISSEUR_TEXTE, new Document(), List.of(
            new Source("stockv2_bons_entree", new Document(), List.of("fournisseur"), "fournisseurId", null, null, "bons_entree"),
            new Source(ProduitStock.COLLECTION, new Document(), List.of("fournisseurPrincipal"), "fournisseurPrincipalId",
                    null, "fournisseurPrincipal", "articles"),
            new Source("production_chimie_mouvements_stock", new Document(), List.of("fournisseur"), "fournisseurId",
                    null, null, "receptions_chimie"),
            new Source(MATIERES_PREMIERES, new Document(), List.of("fournisseurOrigine"), null, null, null, "matieres_premieres"),
            new Source(PHYTO, new Document(), List.of("fournisseurOrigine"), null, null, null, "phyto")),
            Map.of());

    private final MongoTemplate mongoTemplate;
    private final RepriseTiers reprise;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        extensions(MATIERES_PREMIERES, "matieres_premieres", c);
        extensions(PHYTO, "phyto", c);
        appliquerDivergencesTranchees(c);
        reprise.executer(CONFIG, fichier, c);
        if (c.comptages().isEmpty() && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; en attente {}", ID, RepriseTiers.trier(c.comptages()), c.parMotif());
    }

    /** Application d'une décision prise à l'écran : la migration rejouée la relit. */
    public void rejouer() {
        executer();
    }

    private void extensions(String collection, String etiquette, RapportMigration.Contenu c) {
        MongoCollection<Document> extensions = mongoTemplate.getCollection(collection);
        MongoCollection<Document> articles = mongoTemplate.getCollection(ProduitStock.COLLECTION);
        for (Document e : extensions.find(new Document("$or", List.of(new Document("fournisseur", new Document("$exists", true)),
                new Document("fournisseurOrigine", new Document("$type", "string"))))).into(new ArrayList<>())) {
            String texte = nonVide(e.getString("fournisseur")) != null ? e.getString("fournisseur").strip()
                    : nonVide(e.getString("fournisseurOrigine"));
            String articleId = e.getString("articleId");
            Document article = texte == null || articleId == null ? null
                    : articles.find(new Document("_id", RepriseTiers.cle(articleId))).first();
            if (article != null) {
                String duArticle = fournisseurDeLArticle(article);
                if (duArticle == null) {
                    articles.updateOne(new Document("_id", article.get("_id")), new Document("$set",
                            new Document("fournisseurPrincipal", texte).append("updatedAt", Date.from(clock.instant())))
                            .append("$inc", new Document("version", 1L)));
                    c.compter(RapportMigration.Contenu.cle("fournisseurRepris", etiquette));
                } else if (!Normalisation.texte(duArticle).equals(Normalisation.texte(texte))) {
                    if (attente.signaler(NatureRapprochement.FOURNISSEUR_TEXTE, ID, ProduitStock.COLLECTION, articleId,
                            FOURNISSEUR_DIVERGENT, List.of())) {
                        c.compter(RapportMigration.Contenu.cle("fournisseurDivergent", etiquette));
                    }
                }
            }
            if (e.containsKey("fournisseur")) {
                extensions.updateOne(new Document("_id", e.get("_id")), renommage(e, etiquette, c));
            }
        }
    }

    /**
     * {@code fournisseur} → {@code fournisseurOrigine}. Un {@code fournisseurOrigine} déjà présent n'est
     * jamais écrasé : le texte qui en diffère est gardé dans {@code fournisseurNonRepris} (aucune perte),
     * un texte identique ou vide est simplement retiré.
     */
    private static Document renommage(Document e, String etiquette, RapportMigration.Contenu c) {
        Document maj = new Document("$unset", new Document("fournisseur", ""));
        String texte = nonVide(e.getString("fournisseur"));
        String origine = nonVide(e.getString("fournisseurOrigine"));
        if (texte == null) {
            return maj;
        }
        if (origine == null) {
            c.compter(RapportMigration.Contenu.cle("fournisseurRenomme", etiquette));
            return maj.append("$set", new Document("fournisseurOrigine", texte));
        }
        c.compter(RapportMigration.Contenu.cle("origineDejaPresente", etiquette));
        if (!Normalisation.texte(texte).equals(Normalisation.texte(origine))) {
            maj.append("$set", new Document("fournisseurNonRepris", texte));
        }
        return maj;
    }

    /** Texte du fournisseur de l'article : sa fiche si elle est posée, sinon son ancien texte. */
    private String fournisseurDeLArticle(Document article) {
        String id = nonVide(article.getString("fournisseurPrincipalId"));
        if (id != null) {
            Document fiche = mongoTemplate.getCollection(Fournisseur.COLLECTION).find(new Document("_id", RepriseTiers.cle(id))).first();
            if (fiche != null) {
                return fiche.getString("raisonSociale");
            }
        }
        return nonVide(article.getString("fournisseurPrincipal"));
    }

    /** {@code FOURNISSEUR_DIVERGENT} tranché par LIER : l'article prend la fiche choisie. */
    private void appliquerDivergencesTranchees(RapportMigration.Contenu c) {
        List<Rapprochement> traites = mongoTemplate.find(new Query(Criteria.where("nature").is(NatureRapprochement.FOURNISSEUR_TEXTE)
                .and("motif").is(FOURNISSEUR_DIVERGENT).and("statut").is(StatutRapprochement.TRAITE)
                .and("decision.action").is("LIER")), Rapprochement.class);
        for (Rapprochement r : traites) {
            String cible = r.getDecision().getCibleId();
            Document fiche = mongoTemplate.getCollection(Fournisseur.COLLECTION).find(new Document("_id", RepriseTiers.cle(cible))).first();
            if (fiche == null) {
                continue;
            }
            long n = mongoTemplate.getCollection(ProduitStock.COLLECTION).updateOne(
                    new Document("_id", RepriseTiers.cle(r.getObjetId())).append("fournisseurPrincipalId", new Document("$ne", cible)),
                    new Document("$set", new Document("fournisseurPrincipalId", cible)
                            .append("fournisseurPrincipal", fiche.getString("raisonSociale")))
                            .append("$inc", new Document("version", 1L))).getModifiedCount();
            if (n > 0) {
                c.compter("divergencesAppliquees");
            }
        }
    }

    private static String nonVide(String v) {
        return v == null || v.isBlank() ? null : v.strip();
    }
}
