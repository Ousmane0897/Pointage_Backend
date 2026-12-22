package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import com.mongodb.client.MongoCollection;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Moteur commun des reprises client (0049) et fournisseur (0050), lot 1 / 1f, conception §3.4,
 * règle du 17/12. Rejouable, sans rien deviner :
 * <ol>
 *   <li>texte d'un document sans identifiant de tiers, normalisé ({@link Normalisation#texte}) ;</li>
 *   <li><b>une fiche par valeur normalisée distincte</b> : fiche existante de même raison sociale
 *       normalisée (une seule), sinon fiche créée avec un code {@code CLI-}/{@code FRS-} et la raison
 *       sociale de l'occurrence la plus fréquente ; anciennes valeurs en {@code valeursReprises} ;</li>
 *   <li>identifiant posé sur le document ; le texte reste en instantané (sauf champs vivants, voir
 *       {@link Source#instantane()}) ;</li>
 *   <li>décisions de l'écran et du fichier {@code <migration>.csv} (idSource = fiche) : {@code LIER}
 *       fusionne la fiche dans la fiche cible (documents rattachés à la cible, fiche désactivée avec
 *       le motif, {@code fusionneeDans}) ; {@code IGNORER} / {@code DISTINCTS} : rien ne change ;</li>
 *   <li>fiches actives <b>proches</b> (Levenshtein ≤ 2, ou l'une contenue dans l'autre) : cas
 *       {@code TIERS_PROCHE} non bloquant sur la moins fréquente, les plus fréquentes en candidates.</li>
 * </ol>
 * Le rapport ne contient que des identifiants, des comptages et des motifs.
 */
@Component
@RequiredArgsConstructor
public class RepriseTiers {

    public static final String TIERS_PROCHE = "TIERS_PROCHE";
    /** Valeur normalisée portée par plusieurs fiches : rien n'est rattaché, cas sur le document. */
    public static final String TIERS_AMBIGU = "TIERS_AMBIGU";
    static final int LONGUEUR_MINIMALE_PROCHE = 4;

    private final MongoTemplate mongoTemplate;
    private final CodesTiers codes;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    /**
     * Un champ texte d'une collection à rattacher.
     *
     * @param champsTexte  chemins lus dans l'ordre (premier non vide), ex. {@code destinataire.clientNom}
     * @param champId      chemin de l'identifiant posé ; {@code null} : la source ne fait que nourrir les
     *                     fiches (matière première, produit phyto : le fournisseur est lu dans l'article)
     * @param origine      chemin où garder l'ancien texte (site : {@code raisonSocialeOrigine}), ou {@code null}
     * @param instantane   chemin réécrit avec la raison sociale de la fiche (champ vivant), ou {@code null}
     */
    public record Source(String collection, Document filtre, List<String> champsTexte, String champId,
                         String origine, String instantane, String etiquette) {
    }

    /** Ce qui distingue la reprise client de la reprise fournisseur. */
    /**
     * @param bloquants collection → champ d'identifiant : une fiche encore désignée là ne se fusionne
     *                  pas (contrat client : une pièce validée ne change pas de client)
     */
    public record Config(String migrationId, String collectionFiches, String prefixeCode,
                         NatureRapprochement nature, Document champsCreation, List<Source> sources,
                         Map<String, String> bloquants) {
    }

    /** Un document à rattacher, lu une fois. */
    private record Occurrence(Source source, Object id, String texte, String normalise) {
    }

    public void executer(Config cfg, Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        MongoCollection<Document> fiches = mongoTemplate.getCollection(cfg.collectionFiches());
        List<Occurrence> occurrences = lire(cfg, c);
        Map<String, Map<String, Integer>> textes = new TreeMap<>();
        occurrences.forEach(o -> textes.computeIfAbsent(o.normalise(), k -> new TreeMap<>()).merge(o.texte(), 1, Integer::sum));

        Map<String, List<Document>> parNorme = indexer(fiches);
        Map<String, String> ficheParNorme = new HashMap<>();
        for (Map.Entry<String, Map<String, Integer>> e : textes.entrySet()) {
            List<Document> existantes = parNorme.getOrDefault(e.getKey(), List.of());
            Document fiche;
            if (existantes.size() > 1) {
                continue; // TIERS_AMBIGU, signalé document par document
            } else if (existantes.size() == 1) {
                fiche = suivreFusion(fiches, existantes.get(0));
            } else {
                fiche = creer(cfg, fiches, e.getKey(), e.getValue());
                c.compter("fichesCreees");
            }
            ficheParNorme.put(e.getKey(), idTexte(fiche));
        }

        Map<String, Document> fichesParId = new HashMap<>();
        fiches.find().forEach(f -> fichesParId.put(idTexte(f), f));
        for (Occurrence o : occurrences) {
            String ficheId = ficheParNorme.get(o.normalise());
            if (ficheId == null) {
                ficheId = ficheDecidee(cfg, fiches, o);
            }
            if (ficheId == null) {
                List<String> candidats = parNorme.getOrDefault(o.normalise(), List.of()).stream().map(RepriseTiers::idTexte).toList();
                c.rejeter(new RapportMigration.Rejet(o.source().collection(), idTexte(o.id()), TIERS_AMBIGU, candidats));
                attente.signaler(cfg.nature(), cfg.migrationId(), o.source().collection(), idTexte(o.id()), TIERS_AMBIGU, candidats);
                continue;
            }
            if (o.source().champId() == null) {
                continue;
            }
            Document set = new Document(o.source().champId(), ficheId);
            if (o.source().origine() != null) {
                set.append(o.source().origine(), o.texte());
            }
            if (o.source().instantane() != null && fichesParId.containsKey(ficheId)) {
                set.append(o.source().instantane(), fichesParId.get(ficheId).getString("raisonSociale"));
            }
            mongoTemplate.getCollection(o.source().collection()).updateOne(new Document("_id", o.id()), new Document("$set", set));
            c.compter(RapportMigration.Contenu.cle("rattaches", o.source().etiquette()));
        }
        List<String> decidees = appliquerDecisions(cfg, fiches, fichier, c);
        signalerProches(cfg, fiches, frequences(cfg), decidees, c);
    }

    // ------------------------------------------------------------------ lecture des sources

    private List<Occurrence> lire(Config cfg, RapportMigration.Contenu c) {
        List<Occurrence> l = new ArrayList<>();
        for (Source s : cfg.sources()) {
            Document filtre = new Document(s.filtre());
            if (s.champId() != null) {
                filtre.append("$and", List.of(new Document("$or", List.of(
                        new Document(s.champId(), new Document("$not", new Document("$type", "string"))),
                        new Document(s.champId(), "")))));
            }
            for (Document d : mongoTemplate.getCollection(s.collection()).find(filtre)) {
                String texte = null;
                for (String champ : s.champsTexte()) {
                    String v = lireChemin(d, champ);
                    if (v != null && !v.isBlank()) {
                        texte = v.strip();
                        break;
                    }
                }
                String norme = Normalisation.texte(texte);
                if (norme.isEmpty()) {
                    continue; // rien à reprendre (compté par le rapport à blanc du prestataire)
                }
                if (s.champId() != null) {
                    c.compter(RapportMigration.Contenu.cle("lus", s.etiquette()));
                }
                l.add(new Occurrence(s, d.get("_id"), texte, norme));
            }
        }
        return l;
    }

    /** {@code TIERS_AMBIGU} tranché à l'écran par LIER : le document va à la fiche choisie. */
    private String ficheDecidee(Config cfg, MongoCollection<Document> fiches, Occurrence o) {
        Rapprochement.Decision d = attente.decision(cfg.nature(), o.source().collection(), idTexte(o.id()));
        if (d == null || !"LIER".equals(d.getAction()) || d.getCibleId() == null) {
            return null;
        }
        Document cible = fiches.find(new Document("_id", cle(d.getCibleId()))).first();
        return cible == null ? null : idTexte(suivreFusion(fiches, cible));
    }

    public static String lireChemin(Document d, String chemin) {
        Object v = d;
        for (String partie : chemin.split("\\.")) {
            if (!(v instanceof Document doc)) {
                return null;
            }
            v = doc.get(partie);
        }
        return v instanceof String s ? s : null;
    }

    // ------------------------------------------------------------------ fiches

    private Map<String, List<Document>> indexer(MongoCollection<Document> fiches) {
        Map<String, List<Document>> m = new HashMap<>();
        for (Document f : fiches.find()) {
            String n = f.getString("raisonSocialeNormalisee");
            if (n == null || n.isEmpty()) {
                n = Normalisation.texte(f.getString("raisonSociale"));
            }
            if (!n.isEmpty()) {
                m.computeIfAbsent(n, k -> new ArrayList<>()).add(f);
            }
        }
        return m;
    }

    /** Une fiche fusionnée renvoie à sa cible (chaîne suivie, boucle impossible : la cible est active). */
    private Document suivreFusion(MongoCollection<Document> fiches, Document fiche) {
        Document f = fiche;
        for (int i = 0; i < 10 && f.getString("fusionneeDans") != null; i++) {
            Document cible = fiches.find(new Document("_id", cle(f.getString("fusionneeDans")))).first();
            if (cible == null) {
                break;
            }
            f = cible;
        }
        return f;
    }

    private Document creer(Config cfg, MongoCollection<Document> fiches, String norme, Map<String, Integer> textes) {
        String raison = textes.entrySet().stream()
                .max(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue)
                        .thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
                .map(Map.Entry::getKey).orElse(norme);
        Date maintenant = Date.from(clock.instant());
        Document fiche = new Document("_id", new ObjectId())
                .append("code", codes.suivant(cfg.prefixeCode()))
                .append("raisonSociale", raison)
                .append("raisonSocialeNormalisee", norme)
                .append("contacts", List.of())
                .append("valeursReprises", new ArrayList<>(textes.keySet()))
                .append("actif", true)
                .append("creePar", "migration " + cfg.migrationId())
                .append("createdAt", maintenant)
                .append("updatedAt", maintenant)
                .append("version", 0L);
        cfg.champsCreation().forEach(fiche::append);
        fiches.insertOne(fiche);
        return fiche;
    }

    // ------------------------------------------------------------------ décisions

    /**
     * Décisions du fichier ({@code idSource} et {@code idCible} = identifiant <b>ou code</b> de fiche :
     * les codes sont attribués dans l'ordre des raisons sociales normalisées, donc identiques d'une
     * copie à l'autre des mêmes données), puis décisions LIER de l'écran. Rend les fiches décidées par
     * le fichier (plus signalées).
     */
    private List<String> appliquerDecisions(Config cfg, MongoCollection<Document> fiches,
                                            Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        List<String> decidees = new ArrayList<>();
        for (DecisionsMigration.Decision d : fichier.values()) {
            if (d.action() == DecisionsMigration.Action.CREER) {
                throw new IllegalStateException(cfg.migrationId() + " : action CREER sans objet pour une fiche ("
                        + d.idSource() + ") ; LIER ou IGNORER");
            }
            Document fiche = ficheParIdOuCode(fiches, d.idSource());
            if (fiche == null) {
                c.rejeter(new RapportMigration.Rejet(cfg.collectionFiches(), d.idSource(), "DECISION_FICHE_INCONNUE", List.of()));
                continue;
            }
            String ficheId = idTexte(fiche);
            Document cible = d.action() == DecisionsMigration.Action.LIER ? ficheParIdOuCode(fiches, d.idCible()) : null;
            String cibleId = cible == null ? d.idCible() : idTexte(cible);
            if (d.action() == DecisionsMigration.Action.LIER) {
                fusionner(cfg, fiches, fiche, cibleId, "décision " + d.auteur() + " du " + d.date(), c);
            }
            decidees.add(ficheId);
            attente.clore(cfg.nature(), cfg.collectionFiches(), ficheId, Rapprochement.Decision.builder()
                    .action(d.action() == DecisionsMigration.Action.LIER ? "LIER" : "DISTINCTS")
                    .cibleId(cibleId).motif("Fichier de décisions " + cfg.migrationId()).le(clock.instant()).build());
        }
        List<Rapprochement> traites = mongoTemplate.find(new Query(Criteria.where("nature").is(cfg.nature())
                .and("collectionObjet").is(cfg.collectionFiches()).and("motif").is(TIERS_PROCHE)
                .and("statut").is(StatutRapprochement.TRAITE).and("decision.action").is("LIER")), Rapprochement.class);
        for (Rapprochement r : traites) {
            if (decidees.contains(r.getObjetId())) {
                continue;
            }
            Document fiche = fiches.find(new Document("_id", cle(r.getObjetId()))).first();
            if (fiche != null) {
                fusionner(cfg, fiches, fiche, r.getDecision().getCibleId(), r.getDecision().getMotif(), c);
            }
        }
        return decidees;
    }

    private static Document ficheParIdOuCode(MongoCollection<Document> fiches, String idOuCode) {
        if (idOuCode == null || idOuCode.isBlank()) {
            return null;
        }
        Document f = fiches.find(new Document("_id", cle(idOuCode.strip()))).first();
        return f != null ? f : fiches.find(new Document("code", idOuCode.strip())).first();
    }

    /** Documents de la fiche rattachés à la cible (l'instantané reste), fiche désactivée. Sans effet si déjà fait. */
    void fusionner(Config cfg, MongoCollection<Document> fiches, Document fiche, String cibleId, String motif,
                   RapportMigration.Contenu c) {
        String id = idTexte(fiche);
        Document cible = cibleId == null ? null : fiches.find(new Document("_id", cle(cibleId))).first();
        if (cible == null || cibleId.equals(id)) {
            c.rejeter(new RapportMigration.Rejet(cfg.collectionFiches(), id, "DECISION_CIBLE_INCONNUE",
                    cibleId == null ? List.of() : List.of(cibleId)));
            return;
        }
        String bloquant = bloquant(cfg, id);
        if (bloquant != null) {
            c.rejeter(new RapportMigration.Rejet(cfg.collectionFiches(), id, "FUSION_BLOQUEE", List.of(cibleId)));
            c.remarquer("Fiche " + fiche.getString("code") + " non fusionnée : encore désignée dans " + bloquant);
            return;
        }
        int deplaces = 0;
        for (Source s : cfg.sources()) {
            if (s.champId() != null) {
                Document set = new Document(s.champId(), cibleId);
                if (s.instantane() != null) {
                    set.append(s.instantane(), cible.getString("raisonSociale"));
                }
                deplaces += (int) mongoTemplate.getCollection(s.collection())
                        .updateMany(new Document(s.champId(), id), new Document("$set", set))
                        .getModifiedCount();
            }
        }
        if (deplaces > 0) {
            c.ajouter("documentsDeplaces", deplaces);
        }
        if (!cibleId.equals(fiche.getString("fusionneeDans"))) {
            fiches.updateOne(new Document("_id", fiche.get("_id")), new Document("$set", new Document("actif", false)
                    .append("fusionneeDans", cibleId)
                    .append("motifDesactivation", "Fusionnée dans " + cible.getString("code")
                            + (motif == null || motif.isBlank() ? "" : " : " + motif))
                    .append("updatedAt", Date.from(clock.instant())))
                    .append("$inc", new Document("version", 1L)));
            c.compter("fichesFusionnees");
        }
    }

    /** Collection où la fiche est encore désignée et qui interdit la fusion, ou {@code null}. */
    public String bloquant(Config cfg, String ficheId) {
        for (Map.Entry<String, String> b : cfg.bloquants().entrySet()) {
            if (mongoTemplate.getCollection(b.getKey()).countDocuments(new Document(b.getValue(), ficheId)) > 0) {
                return b.getKey();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ fiches proches

    private void signalerProches(Config cfg, MongoCollection<Document> fiches, Map<String, Integer> frequence,
                                 List<String> decidees, RapportMigration.Contenu c) {
        List<Document> actives = fiches.find(new Document("actif", true)).into(new ArrayList<>());
        actives.sort(Comparator.<Document>comparingInt(f -> -frequence.getOrDefault(idTexte(f), 0))
                .thenComparing(f -> String.valueOf(f.getString("code"))));
        for (int i = 1; i < actives.size(); i++) {
            Document f = actives.get(i);
            if (decidees.contains(idTexte(f))) {
                continue;
            }
            String nf = norme(f);
            List<String> candidats = new ArrayList<>();
            for (int j = 0; j < i; j++) {
                if (proches(nf, norme(actives.get(j)))) {
                    candidats.add(idTexte(actives.get(j)));
                }
            }
            if (!candidats.isEmpty() && attente.signaler(cfg.nature(), cfg.migrationId(), cfg.collectionFiches(),
                    idTexte(f), TIERS_PROCHE, candidats)) {
                c.compter("fichesProches");
            }
        }
    }

    /** Documents rattachés à chaque fiche (relu en base : même ordre à chaque passage). */
    private Map<String, Integer> frequences(Config cfg) {
        Map<String, Integer> m = new HashMap<>();
        for (Source s : cfg.sources()) {
            if (s.champId() == null) {
                continue;
            }
            mongoTemplate.getCollection(s.collection()).aggregate(List.of(
                    new Document("$match", new Document(s.champId(), new Document("$type", "string"))),
                    new Document("$group", new Document("_id", "$" + s.champId()).append("n", new Document("$sum", 1)))))
                    .forEach(g -> m.merge(String.valueOf(g.get("_id")), ((Number) g.get("n")).intValue(), Integer::sum));
        }
        return m;
    }

    private static String norme(Document f) {
        String n = f.getString("raisonSocialeNormalisee");
        return n == null || n.isEmpty() ? Normalisation.texte(f.getString("raisonSociale")) : n;
    }

    /** Levenshtein ≤ 2, ou l'une contenue dans l'autre (mots entiers) ; 4 caractères au moins. */
    static boolean proches(String a, String b) {
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) {
            return false;
        }
        String court = a.length() <= b.length() ? a : b;
        String long_ = a.length() <= b.length() ? b : a;
        if (court.length() < LONGUEUR_MINIMALE_PROCHE) {
            return false;
        }
        if ((" " + long_ + " ").contains(" " + court + " ")) {
            return true;
        }
        return long_.length() - court.length() <= 2 && levenshtein(a, b) <= 2;
    }

    static int levenshtein(String a, String b) {
        int[] prec = new int[b.length() + 1];
        int[] cour = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prec[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cour[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cout = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cour[j] = Math.min(Math.min(cour[j - 1] + 1, prec[j] + 1), prec[j - 1] + cout);
            }
            int[] t = prec;
            prec = cour;
            cour = t;
        }
        return prec[b.length()];
    }

    // ------------------------------------------------------------------ outils

    /**
     * Fiche de même raison sociale normalisée que ce texte (une seule, fusion suivie), ou {@code null} :
     * sert aux migrations 1e rejouées après la reprise (article créé pour une matière première).
     */
    public Document ficheParTexte(String collectionFiches, String texte) {
        String n = Normalisation.texte(texte);
        if (n.isEmpty()) {
            return null;
        }
        MongoCollection<Document> fiches = mongoTemplate.getCollection(collectionFiches);
        List<Document> trouvees = fiches.find(new Document("raisonSocialeNormalisee", n)).limit(2).into(new ArrayList<>());
        return trouvees.size() == 1 ? suivreFusion(fiches, trouvees.get(0)) : null;
    }

    /**
     * Fournisseur principal d'un article créé par les migrations 0043 / 0044 (lot 1 / 1e), y compris
     * rejouées après la 0050 (lot 1 / 1f) : texte lu dans {@code fournisseur}, sinon dans
     * {@code fournisseurOrigine} (renommé par la 0050) ; rattaché à la fiche de même raison sociale
     * normalisée s'il n'y en a qu'une, sinon gardé en texte (la 0050 le reprendra).
     */
    public void fournisseurPourArticle(Document extension, Document article) {
        String texte = extension.getString("fournisseur");
        if (texte == null || texte.isBlank()) {
            texte = extension.getString("fournisseurOrigine");
        }
        if (texte == null || texte.isBlank()) {
            return;
        }
        Document fiche = ficheParTexte(com.example.Pointage_Cleanic.entities.finances.Fournisseur.COLLECTION, texte);
        if (fiche != null) {
            article.append("fournisseurPrincipalId", idTexte(fiche)).append("fournisseurPrincipal", fiche.getString("raisonSociale"));
        } else {
            article.append("fournisseurPrincipal", texte.strip());
        }
    }

    static Object cle(String id) {
        return id != null && ObjectId.isValid(id) ? new ObjectId(id) : id;
    }

    static String idTexte(Object id) {
        if (id instanceof Document d) {
            id = d.get("_id");
        }
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }

    /** Comptages lisibles d'un rapport (tri stable), pour les journaux. */
    static Map<String, Integer> trier(Map<String, Integer> m) {
        return new LinkedHashMap<>(new TreeMap<>(m));
    }
}
