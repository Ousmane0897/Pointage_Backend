package com.example.Pointage_Cleanic.migrations.rapprochement;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Fichier de décisions d'une migration (lot 1, conception §3.0 règle 2) :
 * {@code src/main/resources/migrations/decisions/<migrationId>.csv}, versionné, relu à chaque
 * exécution. Une ligne par cas tranché par un humain :
 * <pre>idSource;action;idCible;auteur;date</pre>
 * {@code action} : {@code LIER} (idCible obligatoire), {@code CREER} ou {@code IGNORER} ;
 * date au format {@code yyyy-MM-dd}. Lignes vides et lignes commençant par {@code #} ignorées ; la
 * première ligne d'en-tête ({@code idSource;…}) aussi. Fichier absent = aucune décision.
 * <p>Une ligne mal formée, ou deux décisions pour le même {@code idSource}, <b>refusent la
 * migration</b> : ce fichier engage des données réelles, il ne se lit pas à peu près.
 * <p>Il ne contient que des identifiants techniques, jamais de données personnelles.
 */
@Component
public class DecisionsMigration {

    static final String DOSSIER = "migrations/decisions/";

    public enum Action { LIER, CREER, IGNORER }

    public record Decision(String idSource, Action action, String idCible, String auteur, LocalDate date) {
    }

    public Map<String, Decision> charger(String migrationId) {
        Resource r = new ClassPathResource(DOSSIER + migrationId + ".csv");
        if (!r.exists()) {
            return Map.of();
        }
        try (BufferedReader in = new BufferedReader(new InputStreamReader(r.getInputStream(), StandardCharsets.UTF_8))) {
            return lire(migrationId, in);
        } catch (IOException e) {
            throw new UncheckedIOException("Fichier de décisions illisible : " + DOSSIER + migrationId + ".csv", e);
        }
    }

    static Map<String, Decision> lire(String migrationId, BufferedReader in) throws IOException {
        Map<String, Decision> decisions = new LinkedHashMap<>();
        for (Ligne l : lignes(migrationId, in)) {
            Action action;
            try {
                action = Action.valueOf(l.action().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw erreur(migrationId, l.numero(), "action inconnue (LIER, CREER ou IGNORER)");
            }
            if (action == Action.LIER && l.idCible() == null) {
                throw erreur(migrationId, l.numero(), "LIER exige idCible");
            }
            if (action != Action.LIER && l.idCible() != null) {
                throw erreur(migrationId, l.numero(), action + " n'admet pas d'idCible");
            }
            decisions.put(l.idSource(), new Decision(l.idSource(), action, l.idCible(), l.auteur(), l.date()));
        }
        return Collections.unmodifiableMap(decisions);
    }

    /**
     * Décision d'une migration qui a ses propres actions (lot 1 / 1f, 0052 : {@code EMPLOYEUR},
     * {@code EMPLOYE}, {@code IGNORER}) ; {@code idCible} facultatif, contrôlé par la migration.
     */
    public record DecisionLibre(String idSource, String action, String idCible, String auteur, LocalDate date) {
    }

    /** Même fichier, même format, avec les actions propres à la migration (en majuscules). */
    public Map<String, DecisionLibre> chargerActions(String migrationId, Set<String> actions) {
        Resource r = new ClassPathResource(DOSSIER + migrationId + ".csv");
        if (!r.exists()) {
            return Map.of();
        }
        try (BufferedReader in = new BufferedReader(new InputStreamReader(r.getInputStream(), StandardCharsets.UTF_8))) {
            return lireActions(migrationId, actions, in);
        } catch (IOException e) {
            throw new UncheckedIOException("Fichier de décisions illisible : " + DOSSIER + migrationId + ".csv", e);
        }
    }

    public static Map<String, DecisionLibre> lireActions(String migrationId, Set<String> actions, BufferedReader in)
            throws IOException {
        Map<String, DecisionLibre> decisions = new LinkedHashMap<>();
        for (Ligne l : lignes(migrationId, in)) {
            String action = l.action().toUpperCase(Locale.ROOT);
            if (!actions.contains(action)) {
                throw erreur(migrationId, l.numero(), "action inconnue (" + String.join(", ", new TreeSet<>(actions)) + ")");
            }
            decisions.put(l.idSource(), new DecisionLibre(l.idSource(), action, l.idCible(), l.auteur(), l.date()));
        }
        return Collections.unmodifiableMap(decisions);
    }

    private record Ligne(int numero, String idSource, String action, String idCible, String auteur, LocalDate date) {
    }

    /** Lignes du fichier, contrôles communs : 5 colonnes, idSource et auteur, date, une décision par idSource. */
    private static List<Ligne> lignes(String migrationId, BufferedReader in) throws IOException {
        List<Ligne> lignes = new ArrayList<>();
        Set<String> sources = new HashSet<>();
        String ligne;
        int numero = 0;
        while ((ligne = in.readLine()) != null) {
            numero++;
            String l = ligne.strip();
            if (numero == 1 && l.startsWith("\uFEFF")) {
                l = l.substring(1);
            }
            if (l.isEmpty() || l.startsWith("#") || l.toLowerCase(Locale.ROOT).startsWith("idsource;")) {
                continue;
            }
            String[] c = l.split(";", -1);
            if (c.length != 5) {
                throw erreur(migrationId, numero, "5 colonnes attendues (idSource;action;idCible;auteur;date)");
            }
            String idSource = c[0].strip();
            String idCible = c[2].strip().isEmpty() ? null : c[2].strip();
            String auteur = c[3].strip();
            if (idSource.isEmpty() || auteur.isEmpty()) {
                throw erreur(migrationId, numero, "idSource et auteur obligatoires");
            }
            LocalDate date;
            try {
                date = LocalDate.parse(c[4].strip());
            } catch (DateTimeParseException e) {
                throw erreur(migrationId, numero, "date au format yyyy-MM-dd");
            }
            if (!sources.add(idSource)) {
                throw erreur(migrationId, numero, "deux décisions pour le même idSource");
            }
            lignes.add(new Ligne(numero, idSource, c[1].strip(), idCible, auteur, date));
        }
        return lignes;
    }

    private static IllegalStateException erreur(String migrationId, int ligne, String message) {
        return new IllegalStateException("Fichier de décisions " + DOSSIER + migrationId + ".csv, ligne "
                + ligne + " : " + message);
    }
}
