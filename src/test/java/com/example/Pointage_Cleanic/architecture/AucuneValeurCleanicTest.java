package com.example.Pointage_Cleanic.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D16 (lot 1 / 1c) : plus aucune valeur propre à Cleanic dans le code (gabarits, adresses,
 * domaines). Elles vivent dans les paramètres {@code entreprise.*} et les variables
 * d'environnement. Le test lit chaque ligne de code de {@code src/main/java} (commentaires
 * exclus, nom du paquet et de l'application retirés) et échoue sur toute mention de « cleanic ».
 *
 * <p>Exceptions : {@code ValeursEntrepriseInitiales} (valeurs de départ écrites une fois par la
 * ChangeUnit 0022) et les jeux de données des profils {@code demo} et {@code e2e}, jamais
 * chargés en production.
 */
class AucuneValeurCleanicTest {

    private static final Set<String> EXCEPTIONS = Set.of(
            "ValeursEntrepriseInitiales.java",
            "RhDemoSeed.java", "TerrainDemoSeed.java",
            "E2eComptesSeed.java", "E2eStockSeed.java", "E2eGardeFou.java");

    @Test
    void aucune_valeur_cleanic_dans_le_code() throws IOException {
        List<String> fautes = new ArrayList<>();
        try (Stream<Path> fichiers = Files.walk(Path.of("src/main/java"))) {
            fichiers.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !EXCEPTIONS.contains(p.getFileName().toString()))
                    .forEach(p -> analyser(p, fautes));
        }
        assertThat(fautes).as("valeurs propres à Cleanic dans le code (à porter en paramètres entreprise.*)")
                .isEmpty();
    }

    private static void analyser(Path fichier, List<String> fautes) {
        List<String> lignes;
        try {
            lignes = Files.readAllLines(fichier, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        for (int i = 0; i < lignes.size(); i++) {
            String l = lignes.get(i).strip();
            if (l.startsWith("*") || l.startsWith("//") || l.startsWith("/*")) {
                continue;
            }
            int commentaire = l.indexOf("//");
            String code = commentaire >= 0 && !l.substring(0, commentaire).contains("\"")
                    ? l.substring(0, commentaire) : l;
            code = code.replace("com.example.Pointage_Cleanic", "").replace("PointageCleanicApplication", "");
            if (code.toLowerCase(Locale.ROOT).contains("cleanic")) {
                fautes.add(fichier.getFileName() + ":" + (i + 1));
            }
        }
    }
}
