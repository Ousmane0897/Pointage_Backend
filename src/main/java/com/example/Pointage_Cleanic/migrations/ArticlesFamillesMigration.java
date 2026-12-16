package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.stockv2.CategorieStock;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Famille des articles (lot 1 / 1e, conception §3.3 étape 1, Q12), ChangeUnit 0040,
 * transactionnelle et rejouable.
 *
 * <ol>
 *   <li><b>Famille posée depuis l'ancien type</b> ({@link #FAMILLE_PAR_TYPE}) : MATERIEL existait
 *       déjà comme type et donne la famille matériel. L'ancien type est gardé dans
 *       {@code typeProduitOrigine} ; la nature vaut DURABLE pour le matériel, CONSOMMABLE sinon.</li>
 *   <li><b>Type absent ou inconnu</b> : rien n'est deviné ; décision du fichier
 *       {@code migrations/decisions/0040-articles-familles.csv} ({@code articleId;LIER;FAMILLE;…}) ou
 *       de l'écran, sinon cas {@code TYPE_INCONNU} ouvert dans {@code rapprochements}.</li>
 *   <li><b>Reclassement proposé</b> : un libellé qui évoque un emballage ou du matériel
 *       ({@link #MOTS_CLES}) alors que l'article est dans une autre famille ouvre un cas
 *       {@code RECLASSEMENT_PROPOSE}, <b>non bloquant</b> : l'article garde sa famille tant que
 *       personne ne tranche (LIER vers la famille proposée, ou IGNORER).</li>
 *   <li>Les catégories reçoivent {@code actif = true} (elles ne se suppriment plus).</li>
 * </ol>
 * Rapport (identifiants, motifs et nombres seulement) écrit s'il y a eu quelque chose à faire.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArticlesFamillesMigration {

    public static final String ID = "0040-articles-familles";
    public static final String TYPE_INCONNU = "TYPE_INCONNU";
    public static final String RECLASSEMENT_PROPOSE = "RECLASSEMENT_PROPOSE";

    static final Map<String, String> FAMILLE_PAR_TYPE = Map.of(
            "MATIERE_PREMIERE", "MATIERES_PREMIERES",
            "PRODUIT_FINI", "PRODUITS_FINIS",
            "CONSOMMABLE", "CONSOMMABLES",
            "EPI", "EPI_TENUES",
            "MATERIEL", "MATERIEL");

    /** Mots du libellé normalisé (sans accents, minuscules) qui proposent une autre famille. */
    static final Map<String, Set<String>> MOTS_CLES = new LinkedHashMap<>(Map.of(
            "EMBALLAGES", Set.of("bidon", "flacon", "etiquette", "bouchon", "emballage", "jerrican", "sachet",
                    "fut", "seau vide", "bouteille vide"),
            "MATERIEL", Set.of("monobrosse", "autolaveuse", "aspirateur", "nettoyeur", "karcher", "tondeuse",
                    "debroussailleuse", "escabeau", "echelle", "chariot")));

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        var articles = mongoTemplate.getCollection(ProduitStock.COLLECTION);

        for (Document a : articles.find()) {
            String id = String.valueOf(a.get("_id"));
            String famille = a.getString("famille");
            if (famille == null) {
                String type = a.getString("typeProduit");
                String cible = type == null ? null : FAMILLE_PAR_TYPE.get(type);
                if (cible != null) {
                    poserFamille(id, cible, type);
                    c.compter(RapportMigration.Contenu.cle("famillePosee", cible));
                    famille = cible;
                } else {
                    String decidee = decision(fichier, id, c);
                    if (decidee != null) {
                        poserFamille(id, decidee, type);
                        if (fichier.get(id) != null) {
                            // décision de l'écran : le cas est déjà tranché, rien à clore
                            attente.clore(NatureRapprochement.ARTICLE_FAMILLE, ProduitStock.COLLECTION, id,
                                    decisionFichier(fichier.get(id)));
                        }
                        c.compter("familleDecidee");
                        famille = decidee;
                    } else {
                        c.rejeter(new RapportMigration.Rejet(ProduitStock.COLLECTION, id, TYPE_INCONNU, List.of()));
                        attente.signaler(NatureRapprochement.ARTICLE_FAMILLE, ID, ProduitStock.COLLECTION, id,
                                TYPE_INCONNU, List.of());
                        continue;
                    }
                }
            }
            proposerReclassement(id, famille, a.getString("libelle"), fichier, c);
        }

        long categories = mongoTemplate.updateMulti(new Query(Criteria.where("actif").exists(false)),
                new Update().set("actif", true), CategorieStock.class).getModifiedCount();
        if (categories > 0) {
            c.ajouter("categoriesActivees", (int) categories);
        }

        if (c.comptages().isEmpty() && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; en attente {}", ID, c.comptages(), c.parMotif());
    }

    /** Famille décidée pour un article sans famille : fichier d'abord, puis écran ; {@code null} sinon. */
    private String decision(Map<String, DecisionsMigration.Decision> fichier, String id, RapportMigration.Contenu c) {
        DecisionsMigration.Decision d = fichier.get(id);
        if (d != null && d.action() == Action.LIER) {
            return familleValide(d.idCible());
        }
        Rapprochement.Decision ecran = attente.decision(NatureRapprochement.ARTICLE_FAMILLE, ProduitStock.COLLECTION, id);
        if (ecran != null && "LIER".equals(ecran.getAction())) {
            return ecran.getCibleId();
        }
        return null;
    }

    private void proposerReclassement(String id, String famille, String libelle,
                                      Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        String proposee = familleProposee(libelle);
        if (proposee == null || proposee.equals(famille)) {
            return;
        }
        DecisionsMigration.Decision d = fichier.get(id);
        if (d != null) {
            if (d.action() == Action.LIER) {
                poserFamille(id, familleValide(d.idCible()), null);
                c.compter("reclassementsAppliques");
            } else {
                c.compter("reclassementsIgnores");
            }
            attente.clore(NatureRapprochement.ARTICLE_FAMILLE, ProduitStock.COLLECTION, id, decisionFichier(d));
            return;
        }
        if (attente.decision(NatureRapprochement.ARTICLE_FAMILLE, ProduitStock.COLLECTION, id) != null) {
            return; // tranché à l'écran : la décision a déjà été appliquée par l'écran
        }
        c.rejeter(new RapportMigration.Rejet(ProduitStock.COLLECTION, id, RECLASSEMENT_PROPOSE, List.of(proposee)));
        attente.signaler(NatureRapprochement.ARTICLE_FAMILLE, ID, ProduitStock.COLLECTION, id,
                RECLASSEMENT_PROPOSE, List.of(proposee));
    }

    /** Une famille du fichier de décisions est l'un des 6 codes du CDC §8.1, sinon la migration est refusée. */
    static String familleValide(String famille) {
        if (!FAMILLE_PAR_TYPE.containsValue(famille) && !"EMBALLAGES".equals(famille)) {
            throw new IllegalStateException(ID + " : famille inconnue dans le fichier de décisions : " + famille);
        }
        return famille;
    }

    /** Famille suggérée par un mot du libellé, ou {@code null}. */
    static String familleProposee(String libelle) {
        String n = Normalisation.texte(libelle);
        if (n == null || n.isEmpty()) {
            return null;
        }
        String entoure = " " + n + " ";
        for (String famille : List.of("MATERIEL", "EMBALLAGES")) {
            for (String mot : MOTS_CLES.get(famille)) {
                if (entoure.contains(" " + mot + " ")) {
                    return famille;
                }
            }
        }
        return null;
    }

    /**
     * Reclassement proposé, tranché à l'écran « Cas à trancher » du catalogue ({@code LIER}) : même
     * écriture que par le fichier de décisions (famille et nature de l'article).
     */
    public void appliquerReclassement(String id, String famille) {
        poserFamille(id, familleValide(famille), null);
    }

    private void poserFamille(String id, String famille, String typeOrigine) {
        Update u = new Update().set("famille", famille)
                .set("nature", ("MATERIEL".equals(famille) ? NatureArticle.DURABLE : NatureArticle.CONSOMMABLE).name());
        if (typeOrigine != null) {
            u.set("typeProduitOrigine", typeOrigine).unset("typeProduit");
        }
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(idBrut(id))), u, ProduitStock.COLLECTION);
    }

    /** Les ids des articles sont des ObjectId ; un id texte (jeu ancien) est gardé tel quel. */
    static Object idBrut(String id) {
        return org.bson.types.ObjectId.isValid(id) ? new org.bson.types.ObjectId(id) : id;
    }

    private static Rapprochement.Decision decisionFichier(DecisionsMigration.Decision d) {
        return Rapprochement.Decision.builder().action(d.action().name()).cibleId(d.idCible())
                .motif("Fichier de décisions " + ID).auteurNom(d.auteur()).le(d.date().atStartOfDay()
                        .atZone(java.time.ZoneId.of("Africa/Dakar")).toInstant()).build();
    }
}
