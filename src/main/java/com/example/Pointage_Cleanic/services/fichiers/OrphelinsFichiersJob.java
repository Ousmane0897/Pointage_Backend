package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dépôts GridFS orphelins (lot 1 / 1i, D12) : un contenu est déposé <b>hors transaction</b>, avant sa
 * métadonnée ; si la transaction échoue (ou si le contenu est refusé après dépôt : type non admis),
 * il reste sans métadonnée. Chaque semaine, ce job retire :
 * <ul>
 *   <li>les dépôts ({@code fs.files}) <b>de plus de 7 jours</b> qu'aucune métadonnée {@code fichiers}
 *       ne désigne, avec leurs morceaux ;</li>
 *   <li>les morceaux ({@code fs.chunks}) d'un dépôt inachevé (arrêt brutal pendant l'écriture), dont
 *       l'identifiant date de plus de 7 jours et qui n'ont pas de {@code fs.files}.</li>
 * </ul>
 * Un fichier qui a une métadonnée n'est jamais retiré, quel que soit son statut ({@code REMPLACE},
 * {@code RETIRE} compris). Suppression autorisée par la liste blanche D4
 * ({@code SuppressionsInterditesArchTest}) ; chaque retrait est écrit au journal d'audit
 * ({@code PURGE}, identifiant et taille, jamais le nom ni le contenu). Le délai de 7 jours est une
 * marge technique (une transaction dure quelques secondes), pas une règle métier : il reste en code.
 * Rejouable : un second passage ne trouve rien.
 * <p>
 * <b>Garde-fou</b> : le passage repère d'abord tous les candidats, sans rien retirer. S'il y en a plus
 * que {@code fichiers.orphelins.seuil-alerte} (50 par défaut ; dépôts et dépôts inachevés comptés
 * ensemble), rien n'est retiré : une alerte part au journal applicatif (ERROR) et au journal d'audit
 * ({@code ALERTE}, comptages seulement), et le job attend une intervention : chercher la cause
 * (dépôts qui échouent en série, métadonnées effacées ou restaurées partiellement…) ; s'il s'agit
 * bien d'orphelins, relever la propriété (variable d'environnement
 * {@code FICHIERS_ORPHELINS_SEUILALERTE}) le temps d'un passage, puis la remettre. D'ici là, chaque
 * passage renouvelle l'alerte sans rien retirer.
 */
@Slf4j
@Component
public class OrphelinsFichiersJob {

    static final Duration DELAI = Duration.ofDays(7);
    private static final int LOT = 500;
    static final String OBJET_DEPOT = "depotFichierOrphelin";
    static final String OBJET_MORCEAUX = "morceauxFichierOrphelins";
    static final String OBJET_ALERTE = "nettoyageFichiersOrphelins";

    private final MongoTemplate mongoTemplate;
    private final GridFsTemplate gridFs;
    private final JournalAudit journal;
    private final ExecuteurTransactionnel executeur;
    private final Clock clock;
    private final int seuilAlerte;

    public OrphelinsFichiersJob(MongoTemplate mongoTemplate, GridFsTemplate gridFs, JournalAudit journal,
                                ExecuteurTransactionnel executeur, Clock clock,
                                @Value("${fichiers.orphelins.seuil-alerte:50}") int seuilAlerte) {
        this.mongoTemplate = mongoTemplate;
        this.gridFs = gridFs;
        this.journal = journal;
        this.executeur = executeur;
        this.clock = clock;
        this.seuilAlerte = seuilAlerte;
    }

    /**
     * Résultat d'un passage (comptages seulement). {@code suspendu} : candidats au-delà du seuil, rien
     * n'a été retiré ({@code candidats} en donne le nombre).
     */
    public record Resultat(int depotsRetires, long octetsLiberes, int depotsInachevesRetires,
                           boolean suspendu, int candidats) {
    }

    /** Le dimanche à 03 h 30, heure de Dakar (faible activité). */
    @Scheduled(cron = "${fichiers.orphelins.cron:0 30 3 * * SUN}", zone = "Africa/Dakar")
    public void planifie() {
        Resultat r = nettoyer();
        if (!r.suspendu() && r.depotsRetires() + r.depotsInachevesRetires() > 0) {
            log.info("Fichiers orphelins retirés : {} dépôts ({} octets), {} dépôts inachevés",
                    r.depotsRetires(), r.octetsLiberes(), r.depotsInachevesRetires());
        }
    }

    public Resultat nettoyer() {
        return nettoyer(seuilAlerte);
    }

    /** Passage avec un seuil donné (tests). */
    Resultat nettoyer(int seuil) {
        Instant limite = clock.instant().minus(DELAI);
        // 1. Repérage, sans rien retirer : au plus seuil + 1 candidats gardés en mémoire.
        Map<String, Long> depots = new LinkedHashMap<>();
        int nbDepots = 0;
        List<Document> lot = new ArrayList<>(LOT);
        for (Document f : mongoTemplate.getCollection("fs.files")
                .find(new Document("uploadDate", new Document("$lt", Date.from(limite))))
                .projection(new Document("_id", 1).append("length", 1)).batchSize(LOT)) {
            lot.add(f);
            if (lot.size() == LOT) {
                nbDepots += reperer(lot, depots, seuil);
                lot.clear();
            }
        }
        if (!lot.isEmpty()) {
            nbDepots += reperer(lot, depots, seuil);
        }
        List<ObjectId> inacheves = morceauxInacheves(limite);
        int candidats = nbDepots + inacheves.size();

        // 2. Garde-fou : au-delà du seuil, rien n'est retiré.
        if (candidats > seuil) {
            String motif = "Nettoyage suspendu : " + candidats + " fichiers orphelins à retirer (" + nbDepots
                    + " dépôts, " + inacheves.size() + " dépôts inachevés), au-delà du seuil de " + seuil
                    + ". Rien n'a été retiré ; intervention attendue.";
            log.error("ALERTE fichiers orphelins : {}", motif);
            executeur.executer(() -> journal.enregistrer(ActionAudit.ALERTE, OBJET_ALERTE, null, null, null, null, motif));
            return new Resultat(0, 0, 0, true, candidats);
        }

        // 3. Retrait.
        long octets = 0;
        for (Map.Entry<String, Long> e : depots.entrySet()) {
            gridFs.delete(new Query(Criteria.where("_id").is(new ObjectId(e.getKey()))));
            tracer(OBJET_DEPOT, e.getKey(), "Dépôt sans métadonnée depuis plus de 7 jours (" + e.getValue() + " octets)");
            octets += e.getValue();
        }
        for (ObjectId id : inacheves) {
            mongoTemplate.remove(new Query(Criteria.where("files_id").is(id)), "fs.chunks");
            tracer(OBJET_MORCEAUX, id.toHexString(), "Morceaux d'un dépôt inachevé depuis plus de 7 jours");
        }
        return new Resultat(depots.size(), octets, inacheves.size(), false, candidats);
    }

    /**
     * Ajoute à {@code candidats} les dépôts du lot qu'aucune métadonnée ne désigne (sans dépasser
     * seuil + 1 entrées) ; renvoie leur nombre.
     */
    private int reperer(List<Document> lot, Map<String, Long> candidats, int seuil) {
        Map<String, Long> tailles = new LinkedHashMap<>();
        for (Document d : lot) {
            Object id = d.get("_id");
            if (id instanceof ObjectId oid) {
                Number n = (Number) d.get("length");
                tailles.put(oid.toHexString(), n == null ? 0L : n.longValue());
            }
        }
        Set<String> designes = new HashSet<>(mongoTemplate.findDistinct(
                new Query(Criteria.where("stockageRef").in(tailles.keySet())), "stockageRef", Fichier.class, String.class));
        int n = 0;
        for (Map.Entry<String, Long> e : tailles.entrySet()) {
            if (designes.contains(e.getKey())) {
                continue;
            }
            n++;
            if (candidats.size() <= seuil) {
                candidats.put(e.getKey(), e.getValue());
            }
        }
        return n;
    }

    /** Dépôts inachevés : morceaux sans {@code fs.files}, commencés il y a plus de 7 jours (date de l'identifiant). */
    private List<ObjectId> morceauxInacheves(Instant limite) {
        ObjectId borne = new ObjectId(String.format("%08x", limite.getEpochSecond()) + "0000000000000000");
        // Les dépôts de l'application ont tous un ObjectId (StockageFichiersGridFs) : les autres sont ignorés.
        List<org.bson.BsonValue> valeurs = mongoTemplate.getCollection("fs.chunks")
                .distinct("files_id", new Document("files_id", new Document("$lt", borne)), org.bson.BsonValue.class)
                .into(new ArrayList<>());
        List<ObjectId> ids = new ArrayList<>();
        for (org.bson.BsonValue v : valeurs) {
            if (!v.isObjectId()) {
                continue;
            }
            ObjectId id = v.asObjectId().getValue();
            if (mongoTemplate.getCollection("fs.files").countDocuments(new Document("_id", id)) == 0) {
                ids.add(id);
            }
        }
        return ids;
    }

    private void tracer(String objet, String id, String motif) {
        executeur.executer(() -> journal.enregistrer(ActionAudit.PURGE, objet, id, null, null, null, motif));
    }
}
