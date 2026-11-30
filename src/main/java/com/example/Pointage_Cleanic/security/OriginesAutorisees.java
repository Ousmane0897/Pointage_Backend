package com.example.Pointage_Cleanic.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * Origines navigateur autorisées, partagées par le CORS HTTP ({@link SecurityConfig}) et le
 * point d'entrée WebSocket ({@code WebSocketConfig}) : une seule liste.
 *
 * <p>Depuis le lot 1 / 1c (D16), la liste n'est plus écrite dans le code : elle vient de
 * {@code app.cors.origines} (variable {@code APP_CORS_ORIGINES}, origines séparées par des
 * virgules), <b>obligatoire en production</b> ({@link SecretsRequisVerificateur}). Non renseignée
 * (poste de développement, tests), seules les origines locales sont autorisées.
 *
 * <p>Ce sont des <b>motifs</b> ({@code setAllowedOriginPatterns}) : {@code *} n'est accepté que là
 * où il est écrit (port local). Un joker global ({@code *}) ou de sous-domaine ({@code *.…},
 * qui ouvrirait par exemple le CORS à tout tunnel ngrok) refuse le démarrage.
 */
@Component
public class OriginesAutorisees {

    /** Origines du poste de développement, utilisées quand la variable est vide. */
    public static final List<String> LOCALES = List.of(
            "http://localhost",
            "http://localhost:4200",
            "http://127.0.0.1:*"
    );

    private final List<String> motifs;

    public OriginesAutorisees(@Value("${app.cors.origines:}") String origines) {
        this.motifs = analyser(origines);
    }

    public List<String> motifs() {
        return motifs;
    }

    static List<String> analyser(String origines) {
        List<String> liste = origines == null ? List.of() : Arrays.stream(origines.split(","))
                .map(String::trim)
                .filter(o -> !o.isEmpty())
                .toList();
        if (liste.isEmpty()) {
            return LOCALES;
        }
        for (String o : liste) {
            if (o.equals("*") || o.contains("*.") || !o.matches("https?://[^\s/]+")) {
                throw new IllegalStateException("APP_CORS_ORIGINES : origine refusée « " + o
                        + " » (attendu : schéma et hôte, sans chemin ni joker de domaine).");
            }
        }
        return List.copyOf(liste);
    }
}
