package com.example.Pointage_Cleanic.migrations.rapprochement;

import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Rapport d'une migration de rapprochement dans {@code migration_rapports} (lot 1, conception §3.0
 * règle 1 ; 1d). Forme : {@code {migrationId, le, comptages, parMotif, rejets[{collection, id, motif,
 * candidatsIds}], remarques}}. <b>Aucune donnée personnelle en clair</b> : des identifiants
 * techniques, des motifs et des nombres ; une remarque qui cite un e-mail le masque
 * ({@link Normalisation#masquerEmail}).
 */
@Component
@RequiredArgsConstructor
public class RapportMigration {

    public static final String COLLECTION = "migration_rapports";

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    /** Un cas non univoque : jamais fusionné en silence (§3.0 règle 1). */
    public record Rejet(String collection, String id, String motif, List<String> candidatsIds) {
        public Rejet {
            candidatsIds = candidatsIds == null ? List.of() : List.copyOf(candidatsIds);
        }

        Document versDocument() {
            return new Document("collection", collection).append("id", id).append("motif", motif)
                    .append("candidatsIds", candidatsIds);
        }
    }

    /** Accumule comptages, rejets et remarques pendant une exécution, puis les écrit en une fois. */
    public static final class Contenu {
        private final Map<String, Integer> comptages = new LinkedHashMap<>();
        private final List<Rejet> rejets = new ArrayList<>();
        private final List<String> remarques = new ArrayList<>();

        /**
         * Clé de comptage sans point ni {@code $} (lot 1 / 1d, B10, consigne du 10/12) : un point
         * ferait d'une clé un chemin dans les requêtes et les mises à jour MongoDB.
         */
        static String cleValide(String cle) {
            if (cle == null || cle.isBlank() || cle.contains(".") || cle.startsWith("$")) {
                throw new IllegalArgumentException("Clé de comptage invalide (ni point ni $) : " + cle);
            }
            return cle;
        }

        /** Clé composée en camelCase : {@code ("fichesEnDoublon", "DOUBLON_MATRICULE")} → {@code fichesEnDoublonDoublonMatricule}. */
        public static String cle(String prefixe, String suffixe) {
            StringBuilder b = new StringBuilder(prefixe);
            for (String mot : suffixe.split("[_\\s.-]+")) {
                if (!mot.isEmpty()) {
                    b.append(Character.toUpperCase(mot.charAt(0))).append(mot.substring(1).toLowerCase());
                }
            }
            return b.toString();
        }

        public Contenu compter(String cle) {
            return ajouter(cle, 1);
        }

        public Contenu ajouter(String cle, int n) {
            comptages.merge(cleValide(cle), n, Integer::sum);
            return this;
        }

        public Contenu fixer(String cle, int n) {
            comptages.put(cleValide(cle), n);
            return this;
        }

        public Contenu rejeter(Rejet r) {
            rejets.add(r);
            return this;
        }

        public Contenu remarquer(String r) {
            remarques.add(r);
            return this;
        }

        public Map<String, Integer> comptages() {
            return comptages;
        }

        public List<Rejet> rejets() {
            return rejets;
        }

        /** Nombre de rejets par motif, trié. */
        public Map<String, Integer> parMotif() {
            Map<String, Integer> m = new TreeMap<>();
            rejets.forEach(r -> m.merge(r.motif(), 1, Integer::sum));
            return m;
        }
    }

    public void ecrire(String migrationId, Contenu contenu) {
        mongoTemplate.insert(new Document("migrationId", migrationId)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document(new LinkedHashMap<>(contenu.comptages)))
                .append("parMotif", new Document(new LinkedHashMap<>(contenu.parMotif())))
                .append("rejets", contenu.rejets.stream().map(Rejet::versDocument).toList())
                .append("remarques", contenu.remarques), COLLECTION);
    }
}
