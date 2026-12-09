package com.example.Pointage_Cleanic.migrations.droits;

import com.example.Pointage_Cleanic.services.parametres.CatalogueListes;
import org.springframework.context.ApplicationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.expression.EvaluationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.expression.ExpressionUtils;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.util.SimpleMethodInvocation;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Inventaire des routes de l'application et évaluation directe de leur {@code @PreAuthorize}
 * (méthode, sinon classe) pour l'utilisateur placé dans le {@code SecurityContextHolder}.
 *
 * <p>Une requête factice de la bonne méthode HTTP est posée dans le {@code RequestContextHolder} :
 * depuis 1g, {@code @droits.peut('cle')} sans niveau déduit le niveau de la méthode HTTP.
 *
 * <p>Les expressions qui lisent un argument ({@code #module}, {@code #liste}) donnent une clé par
 * valeur possible de l'argument (modules du catalogue des paramètres, listes du catalogue).
 */
final class OracleRoutes {

    static final List<String> MODULES = Arrays.asList("entreprise", "rh", "terrain", "stock", "productionChimie", null);

    record Route(String cle, String beanNom, Method methode, String expression, String methodeHttp,
                 String argNom, String argValeur) {

        boolean evaluer(ApplicationContext ctx) {
            if (expression == null) {
                return true;
            }
            Object cible = ctx.getBean(beanNom);
            String[] noms = new DefaultParameterNameDiscoverer().getParameterNames(methode);
            Object[] args = new Object[methode.getParameterCount()];
            if (argNom != null && noms != null) {
                for (int i = 0; i < noms.length; i++) {
                    if (argNom.equals(noms[i])) {
                        args[i] = argValeur;
                    }
                }
            }
            MockHttpServletRequest requete = new MockHttpServletRequest(methodeHttp, "/");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(requete));
            try {
                DefaultMethodSecurityExpressionHandler h = new DefaultMethodSecurityExpressionHandler();
                h.setApplicationContext(ctx);
                EvaluationContext ec = h.createEvaluationContext(
                        SecurityContextHolder.getContext()::getAuthentication,
                        new SimpleMethodInvocation(cible, methode, args));
                return ExpressionUtils.evaluateAsBoolean(h.getExpressionParser().parseExpression(expression), ec);
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }
        }
    }

    private OracleRoutes() {
    }

    static List<Route> routes(ApplicationContext ctx, CatalogueListes catalogueListes) {
        RequestMappingHandlerMapping mapping = ctx.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        List<Route> routes = new ArrayList<>();
        mapping.getHandlerMethods().forEach((info, hm) -> ajouter(routes, info, hm, catalogueListes));
        routes.sort(Comparator.comparing(Route::cle));
        return routes;
    }

    private static void ajouter(List<Route> routes, RequestMappingInfo info, HandlerMethod hm, CatalogueListes catalogueListes) {
        Class<?> classe = hm.getBeanType();
        if (!classe.getPackageName().startsWith("com.example.Pointage_Cleanic")) {
            return;
        }
        Method m = hm.getMethod();
        PreAuthorize pa = AnnotatedElementUtils.findMergedAnnotation(m, PreAuthorize.class);
        if (pa == null) {
            pa = AnnotatedElementUtils.findMergedAnnotation(classe, PreAuthorize.class);
        }
        String expression = pa == null ? null : pa.value();
        Set<RequestMethod> methodes = info.getMethodsCondition().getMethods();
        List<String> verbes = methodes.isEmpty() ? List.of("GET")
                : methodes.stream().map(Enum::name).sorted().toList();
        String beanNom = hm.getBean() instanceof String n ? n : null;
        for (String chemin : info.getPatternValues()) {
            for (String verbe : verbes) {
                String base = verbe + " " + chemin;
                if (expression != null && expression.contains("#module")) {
                    for (String module : MODULES) {
                        routes.add(new Route(base + " ?module=" + module, beanNom, m, expression, verbe, "module", module));
                    }
                } else if (expression != null && expression.contains("#liste")) {
                    for (var liste : catalogueListes.toutes()) {
                        routes.add(new Route(base + " ?liste=" + liste.id(), beanNom, m, expression, verbe, "liste", liste.id()));
                    }
                } else {
                    routes.add(new Route(base, beanNom, m, expression, verbe, null, null));
                }
            }
        }
    }
}
