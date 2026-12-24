package com.example.Pointage_Cleanic.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>Décision C5 du 01/12</b> : toute route qui valide, approuve, refuse, annule ou clôture déclare
 * son niveau <b>explicitement</b> (VALIDATION ou TOUT), sans passer par la déduction GET / POST de
 * {@code @droits.peut('cle')}.
 *
 * <p>Formes acceptées dans le {@code @PreAuthorize} (méthode, sinon classe) :
 * {@code @droits.peut('cle', 'VALIDATION' | 'TOUT')}, {@code DroitsExpr.PARAMETRES_DECISION}, ou
 * {@code @droits.verifieParLeService('VALIDATION' | 'TOUT')} quand le service tranche (circuit des
 * congés). Les exceptions, nommées et justifiées, sont dans {@link #EXCEPTIONS}.
 *
 * <p>Liste produite : {@code build/rapports-1g/niveaux-explicites.txt} (toutes les routes dont le
 * niveau est déclaré explicitement, décisions et lectures confondues).
 */
class NiveauxExplicitesArchTest {

    static final Pattern DECISION = Pattern.compile(
            "(^|/)(valider|refuser|approuver|annuler|cloture|cloturer|decider|validation)$");
    static final Pattern NIVEAU_DECISION = Pattern.compile(
            "'(VALIDATION|TOUT)'|PARAMETRES_DECISION");
    static final Pattern NIVEAU_EXPLICITE = Pattern.compile(
            "@droits\\.(peut\\('[^']+',\\s*'(LECTURE|SAISIE|VALIDATION|TOUT)'\\)|verifieParLeService\\('(VALIDATION|TOUT)'\\))");

    /**
     * Routes de décision au niveau SAISIE, justifiées : leur nom contient « validation » mais ce
     * n'est pas une décision ; la décision vient après.
     */
    static final Map<String, String> EXCEPTIONS = Map.of(
            "POST /api/stock/inventaires/{id}/validation",
            "Étape « validation des comptages » de l'inventaire, ouverte à tout porteur de stock.inventaires "
                    + "avant 1g ; la décision est la clôture (VALIDATION).");

    @Test
    void les_routes_de_decision_declarent_leur_niveau() throws Exception {
        List<String> manquants = new ArrayList<>();
        Map<String, String> explicites = new TreeMap<>();
        for (Route r : routes()) {
            String expr = r.expression();
            if (expr != null && NIVEAU_EXPLICITE.matcher(expressionSource(r)).find()) {
                explicites.put(r.cle(), expr);
            }
            if (r.verbe().equals("GET") || !DECISION.matcher(r.chemin()).find()) {
                continue;
            }
            if (EXCEPTIONS.containsKey(r.cle())) {
                assertThat(expr).as(r.cle()).contains("'SAISIE'");
                continue;
            }
            if (expr == null || !NIVEAU_DECISION.matcher(expressionSource(r)).find()) {
                manquants.add(r.cle() + " -> " + expr);
            }
        }
        StringBuilder rapport = new StringBuilder("Routes dont le niveau est déclaré explicitement (lot 1 / 1g, C5)\n\n");
        explicites.forEach((cle, expr) -> rapport.append(cle).append("  ").append(expr).append('\n'));
        rapport.append("\nExceptions :\n");
        EXCEPTIONS.forEach((cle, raison) -> rapport.append(cle).append(" : ").append(raison).append('\n'));
        Path sortie = Path.of("build/rapports-1g/niveaux-explicites.txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, rapport.toString());

        assertThat(manquants).as("routes de décision sans niveau explicite (VALIDATION ou TOUT)").isEmpty();
        assertThat(explicites).as("au moins les routes de décision recensées en 1g").hasSizeGreaterThan(25);
    }

    static final Pattern RETRAIT = Pattern.compile("(^|/)retirer$");
    static final Pattern NIVEAU_RETRAIT = Pattern.compile(
            "@droits\\.(peut\\('[^']+',\\s*'(SAISIE|VALIDATION|TOUT)'\\)|verifieParLeService\\('(SAISIE|VALIDATION|TOUT)'\\))");

    /**
     * Lot 1 / 1i (B7) : un retrait (pièce jointe, fichier d'une place fixe) n'est pas une décision ; il
     * garde le niveau de l'écriture qu'il remplace (SAISIE, comme l'ancien {@code DELETE}), mais le
     * déclare explicitement, sans la déduction GET / POST.
     */
    @Test
    void les_routes_de_retrait_declarent_leur_niveau() {
        List<String> manquants = new ArrayList<>();
        int retraits = 0;
        for (Route r : routes()) {
            if (r.verbe().equals("GET") || !RETRAIT.matcher(r.chemin()).find()) {
                continue;
            }
            retraits++;
            if (!NIVEAU_RETRAIT.matcher(expressionSource(r)).find()) {
                manquants.add(r.cle() + " -> " + r.expression());
            }
        }
        assertThat(retraits).as("routes de retrait de 1i (fichier, contrat, fiche de sécurité)").isGreaterThanOrEqualTo(3);
        assertThat(manquants).as("routes de retrait sans niveau explicite").isEmpty();
    }

    record Route(String verbe, String chemin, String expression, Method methode) {
        String cle() {
            return verbe + " " + chemin;
        }
    }

    /** L'expression telle qu'écrite (les constantes de DroitsExpr sont déjà résolues par le compilateur). */
    private static String expressionSource(Route r) {
        return r.expression() == null ? "" : r.expression();
    }

    static List<Route> routes() {
        List<Route> l = new ArrayList<>();
        for (JavaClass jc : new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.example.Pointage_Cleanic.controllers")) {
            Class<?> c;
            try {
                c = Class.forName(jc.getName());
            } catch (ClassNotFoundException e) {
                continue;
            }
            if (!c.isAnnotationPresent(RestController.class)) {
                continue;
            }
            RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(c, RequestMapping.class);
            String prefixe = base == null || base.path().length == 0 ? "" : base.path()[0];
            PreAuthorize surClasse = AnnotatedElementUtils.findMergedAnnotation(c, PreAuthorize.class);
            for (Method m : c.getDeclaredMethods()) {
                RequestMapping rm = AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                if (rm == null) {
                    continue;
                }
                PreAuthorize pa = AnnotatedElementUtils.findMergedAnnotation(m, PreAuthorize.class);
                String expr = pa != null ? pa.value() : surClasse != null ? surClasse.value() : null;
                String[] chemins = rm.path().length == 0 ? new String[]{""} : rm.path();
                String verbe = rm.method().length == 0
                        ? (AnnotatedElementUtils.hasAnnotation(m, GetMapping.class) ? "GET" : "GET")
                        : rm.method()[0].name();
                for (String chemin : chemins) {
                    l.add(new Route(verbe, prefixe + chemin, expr, m));
                }
            }
        }
        return l;
    }
}
