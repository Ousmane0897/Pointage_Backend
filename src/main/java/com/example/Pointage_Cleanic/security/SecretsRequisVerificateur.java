package com.example.Pointage_Cleanic.security;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Refuse de démarrer en profil {@code prod} si un secret obligatoire manque.
 *
 * <p>Enregistré dans {@code META-INF/spring.factories} : un {@link EnvironmentPostProcessor} est
 * instancié avant le contexte, donc {@code @Profile} n'y aurait aucun effet — le profil actif est
 * lu ici même. Exécuté en dernier ({@link Ordered#LOWEST_PRECEDENCE}) pour voir l'environnement
 * complet (variables d'environnement, {@code .env} importé, fichiers {@code application-*.yml}).
 *
 * <p>Le message d'erreur ne liste que les <b>noms</b> des variables manquantes, jamais de valeur.
 */
public class SecretsRequisVerificateur implements EnvironmentPostProcessor, Ordered {

    /** Variables sans lesquelles la production ne doit pas démarrer. */
    static final List<String> SECRETS_REQUIS_PROD = List.of(
            "JWT_SECRET",
            "MAIL_USERNAME",
            "MAIL_PASSWORD",
            "GOOGLE_MAPS_API_KEY",
            // Compte applicatif MongoDB (replica set authentifié, lot 1 / 1a).
            "MONGO_APP_USERNAME",
            "MONGO_APP_PASSWORD",
            // Valeurs propres au déploiement, sorties du code (lot 1 / 1c, D16) : origines du CORS
            // et URL publique du front (liens des e-mails).
            "APP_CORS_ORIGINES",
            "APP_FRONTEND_BASE_URL"
    );

    /** Valeurs admises de {@code sms.fournisseur} (lot 1 / 1k). Le fournisseur réel s'y ajoutera (Q3). */
    static final List<String> FOURNISSEURS_SMS = List.of("factice", "aucun");

    /**
     * Variables d'environnement exigées en prod par fournisseur SMS (lot 1 / 1k). Vide tant que la
     * Direction n'a pas choisi (Q3) : le branchement du fournisseur réel y ajoutera ses {@code SMS_*}.
     */
    static final Map<String, List<String>> SECRETS_PAR_FOURNISSEUR = Map.of();

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        verifier(environment);
        verifierFournisseurSms(environment);
    }

    /**
     * Fournisseur SMS (lot 1 / 1k, décision du 28/12) : valeur inconnue refusée partout ; en prod,
     * le faux fournisseur est <b>refusé sans dérogation</b>, et un fournisseur réel exige ses secrets.
     * Sans fournisseur réel ({@code aucun}, défaut en prod), l'application démarre.
     */
    static void verifierFournisseurSms(ConfigurableEnvironment environment) {
        String fournisseur = environment.getProperty("sms.fournisseur", "factice").trim().toLowerCase(java.util.Locale.ROOT);
        if (!FOURNISSEURS_SMS.contains(fournisseur)) {
            throw new IllegalStateException("Démarrage refusé : fournisseur SMS inconnu (sms.fournisseur / SMS_FOURNISSEUR). "
                    + "Valeurs admises : " + String.join(", ", FOURNISSEURS_SMS) + ".");
        }
        boolean prod = Arrays.stream(environment.getActiveProfiles()).anyMatch("prod"::equalsIgnoreCase);
        if (!prod) {
            return;
        }
        if ("factice".equals(fournisseur)) {
            throw new IllegalStateException("Démarrage refusé (profil prod) : le faux fournisseur SMS (factice) "
                    + "n'est pas admis en production. Laissez SMS_FOURNISSEUR vide ou à « aucun » tant que le "
                    + "fournisseur réel n'est pas branché.");
        }
        List<String> manquants = SECRETS_PAR_FOURNISSEUR.getOrDefault(fournisseur, List.of()).stream()
                .filter(nom -> {
                    String valeur = environment.getProperty(nom);
                    return valeur == null || valeur.isBlank();
                })
                .toList();
        if (!manquants.isEmpty()) {
            throw new IllegalStateException("Démarrage refusé (profil prod) : variable(s) du fournisseur SMS absente(s) "
                    + "ou vide(s) : " + String.join(", ", manquants) + ".");
        }
    }

    static void verifier(ConfigurableEnvironment environment) {
        boolean prod = Arrays.stream(environment.getActiveProfiles()).anyMatch("prod"::equalsIgnoreCase);
        if (!prod) {
            return;
        }
        List<String> manquants = SECRETS_REQUIS_PROD.stream()
                .filter(nom -> {
                    String valeur = environment.getProperty(nom);
                    return valeur == null || valeur.isBlank();
                })
                .toList();
        if (!manquants.isEmpty()) {
            throw new IllegalStateException(
                    "Démarrage refusé (profil prod) : variable(s) d'environnement obligatoire(s) absente(s) ou vide(s) : "
                            + String.join(", ", manquants)
                            + ". Renseignez-les dans le fichier .env du serveur (modèle : .env.example).");
        }
    }

    /** Variables de l'amorçage du premier compte Direction (lot 1 / 1g). */
    static final List<String> SECRETS_AMORCAGE = List.of("SUPERADMIN_EMAIL", "SUPERADMIN_INITIAL_PASSWORD");

    /**
     * Amorçage du premier compte Direction (lot 1 / 1g) : appelé par {@code AmorcageSuperadmin}
     * <b>seulement quand la base n'a aucun compte DIRECTION actif</b> (il faut la base pour le
     * savoir, d'où un appel après le démarrage du contexte et non dans
     * {@link #postProcessEnvironment}). En profil {@code prod}, une variable absente ou vide refuse
     * le démarrage ; ailleurs, la liste des manquantes est renvoyée (l'amorçage est sauté).
     */
    public static List<String> verifierAmorcage(org.springframework.core.env.Environment environment) {
        List<String> manquants = SECRETS_AMORCAGE.stream()
                .filter(nom -> {
                    String valeur = environment.getProperty(nom);
                    return valeur == null || valeur.isBlank();
                })
                .toList();
        boolean prod = Arrays.stream(environment.getActiveProfiles()).anyMatch("prod"::equalsIgnoreCase);
        if (prod && !manquants.isEmpty()) {
            throw new IllegalStateException(
                    "Démarrage refusé (profil prod) : aucun compte Direction actif en base et variable(s) d'amorçage "
                            + "absente(s) ou vide(s) : " + String.join(", ", manquants)
                            + ". Renseignez-les dans le fichier .env du serveur (modèle : .env.example).");
        }
        return manquants;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
