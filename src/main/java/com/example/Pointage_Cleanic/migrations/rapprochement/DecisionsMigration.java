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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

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
        String ligne;
        int numero = 0;
        while ((ligne = in.readLine()) != null) {
            numero++;
            String l = ligne.strip();
            if (numero == 1 && l.startsWith("﻿")) {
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
            Action action;
            try {
                action = Action.valueOf(c[1].strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw erreur(migrationId, numero, "action inconnue (LIER, CREER ou IGNORER)");
            }
            if (action == Action.LIER && idCible == null) {
                throw erreur(migrationId, numero, "LIER exige idCible");
            }
            if (action != Action.LIER && idCible != null) {
                throw erreur(migrationId, numero, action + " n'admet pas d'idCible");
            }
            LocalDate date;
            try {
                date = LocalDate.parse(c[4].strip());
            } catch (DateTimeParseException e) {
                throw erreur(migrationId, numero, "date au format yyyy-MM-dd");
            }
            if (decisions.putIfAbsent(idSource, new Decision(idSource, action, idCible, auteur, date)) != null) {
                throw erreur(migrationId, numero, "deux décisions pour le même idSource");
            }
        }
        return Collections.unmodifiableMap(decisions);
    }

    private static IllegalStateException erreur(String migrationId, int ligne, String message) {
        return new IllegalStateException("Fichier de décisions " + DOSSIER + migrationId + ".csv, ligne "
                + ligne + " : " + message);
    }
}
