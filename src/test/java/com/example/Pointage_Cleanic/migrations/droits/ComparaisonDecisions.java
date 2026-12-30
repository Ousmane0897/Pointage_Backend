package com.example.Pointage_Cleanic.migrations.droits;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.rh.NiveauValidationConge;
import com.example.Pointage_Cleanic.migrations.droits.JeuComptesAvant.CompteAvant;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.services.MyUserDetailsService;
import com.example.Pointage_Cleanic.services.parametres.CatalogueListes;
import com.example.Pointage_Cleanic.services.rh.CongeDestinataireService;
import com.example.Pointage_Cleanic.services.rh.CongeIdentiteService;
import com.example.Pointage_Cleanic.services.stockv2.BonMailNotificationService;
import com.example.Pointage_Cleanic.services.stockv2.HabilitationStock;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Décisions d'accès <b>avant</b> (capturées sur le code d'avant 1g : {@code decisions-avant.json})
 * et <b>après</b> (recalculées sur le code de 1g, après la migration 0025 du même jeu de comptes),
 * pour {@code MigrationDroitsIT} et {@code MigrationDirectriceIT}.
 *
 * <p>La comparaison porte sur la <b>décision effective</b> : pour une route dont l'ancien code
 * refusait aussi dans le service (valider un bon, clôturer un inventaire, écrire un jour férié…),
 * la décision est « route ET contrôle de service », avant comme après ({@link #ROUTE_VERS_SERVICE}).
 */
final class ComparaisonDecisions {

    /** Routes dont la décision effective dépend aussi d'un contrôle de service. */
    static final Map<String, String> ROUTE_VERS_SERVICE = routeVersService();

    record Decisions(Map<String, Set<String>> routes, Map<String, Set<String>> services) {

        boolean route(String cle, String email) {
            return routes.getOrDefault(cle, Set.of()).contains(email);
        }

        boolean service(String fait, String email) {
            return services.getOrDefault(fait, Set.of()).contains(email);
        }

        /** Décision effective d'une route (route ET contrôle de service s'il y en a un). */
        boolean effective(String cle, String email) {
            String fait = ROUTE_VERS_SERVICE.get(sansArgument(cle));
            return route(cle, email) && (fait == null || service(fait, email));
        }
    }

    private ComparaisonDecisions() {
    }

    private static Map<String, String> routeVersService() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String bon : List.of("bons-entree", "bons-sortie")) {
            for (String action : List.of("valider", "refuser", "annuler")) {
                m.put("POST /api/stock/" + bon + "/{id}/" + action, "stock.bons.validerRefuserAnnuler");
            }
        }
        m.put("POST /api/stock/inventaires/{id}/annuler", "stock.inventaires.annuler");
        m.put("POST /api/stock/inventaires/{id}/cloture", "stock.inventaires.cloturer");
        m.put("DELETE /api/stock/categories/{id}", "stock.referentiel.supprimer");
        m.put("DELETE /api/stock/produits/{id}", "stock.referentiel.supprimer");
        m.put("POST /api/temps-presences/jours-feries", "conges.deposerPourTous");
        m.put("PUT /api/temps-presences/jours-feries/{id}", "conges.deposerPourTous");
        m.put("POST /api/temps-presences/jours-feries/{id}/annuler", "conges.deposerPourTous");
        m.put("POST /api/temps-presences/jours-feries/dupliquer", "conges.deposerPourTous");
        return Map.copyOf(m);
    }

    static String sansArgument(String cle) {
        int i = cle.indexOf(" ?");
        return i < 0 ? cle : cle.substring(0, i);
    }

    /** Décisions capturées avant 1g. */
    static Decisions avant() throws Exception {
        try (InputStream in = ComparaisonDecisions.class.getResourceAsStream("/migration-1g/decisions-avant.json")) {
            JsonNode racine = new ObjectMapper().readTree(in);
            return new Decisions(lire(racine.get("routes")), lire(racine.get("services")));
        }
    }

    private static Map<String, Set<String>> lire(JsonNode n) {
        Map<String, Set<String>> m = new TreeMap<>();
        n.fields().forEachRemaining(e -> {
            Set<String> s = new TreeSet<>();
            e.getValue().forEach(v -> s.add(v.asText()));
            m.put(e.getKey(), s);
        });
        return m;
    }

    /** Décisions recalculées sur le code de 1g, pour chaque compte du jeu (déjà migré). */
    static Decisions apres(ApplicationContext ctx) throws Exception {
        MyUserDetailsService userDetails = ctx.getBean(MyUserDetailsService.class);
        Droits droits = ctx.getBean(Droits.class);
        HabilitationStock habilitation = ctx.getBean(HabilitationStock.class);
        CongeIdentiteService identite = ctx.getBean(CongeIdentiteService.class);
        CongeDestinataireService destinataires = ctx.getBean(CongeDestinataireService.class);
        List<OracleRoutes.Route> routes = OracleRoutes.routes(ctx, ctx.getBean(CatalogueListes.class));

        Set<String> destinatairesBon = destinatairesBon(ctx.getBean(BonMailNotificationService.class),
                ctx.getBean(com.example.Pointage_Cleanic.repositories.comptes.CompteRepository.class));
        Set<String> destinatairesRh = destinataires.rh();
        Set<String> destinatairesDg = destinataires.directionGenerale();

        Map<String, Set<String>> decisionsRoutes = new TreeMap<>();
        Map<String, Set<String>> decisionsServices = new TreeMap<>();
        for (CompteAvant c : JeuComptesAvant.comptes()) {
            boolean connexion = connexionAcceptee(userDetails, c.email());
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(c.email(), "x", List.of()));
            try {
                for (OracleRoutes.Route r : routes) {
                    decisionsRoutes.computeIfAbsent(r.cle(), k -> new TreeSet<>());
                    if (connexion && r.evaluer(ctx)) {
                        decisionsRoutes.get(r.cle()).add(c.email());
                    }
                }
                Map<String, Boolean> f = new TreeMap<>();
                f.put("connexion.acceptee", connexion);
                f.put("stock.bons.validerRefuserAnnuler",
                        droits.peut("stock.bonsEntree", NiveauDroit.VALIDATION) && droits.peut("stock.bonsSortie", NiveauDroit.VALIDATION)
                                && droits.peut("stock.bonsEntree", NiveauDroit.TOUT) && droits.peut("stock.bonsSortie", NiveauDroit.TOUT));
                f.put("stock.inventaires.annuler", droits.peut("stock.inventaires", NiveauDroit.TOUT));
                f.put("stock.inventaires.cloturer", droits.peut("stock.inventaires", NiveauDroit.VALIDATION));
                f.put("stock.referentiel.supprimer", droits.peut("stock.catalogue", NiveauDroit.TOUT));
                f.put("stock.documents.agirPourTousAuteurs", habilitation.agitPourTousLesAuteurs());
                List<NiveauValidationConge> niveaux = identite.niveauxValidables();
                f.put("conges.valider.superieur", niveaux.contains(NiveauValidationConge.SUPERIEUR));
                f.put("conges.valider.rh", niveaux.contains(NiveauValidationConge.RH));
                f.put("conges.valider.directionGenerale", niveaux.contains(NiveauValidationConge.DIRECTION_GENERALE));
                f.put("conges.deposerPourTous", identite.peutCreerPourAutrui());
                f.put("conges.lireTout", identite.perimetreLecture().voitTout());
                f.put("conges.deposerPourSubordonne", identite.perimetreDepot().voitEmploye(c.subordonneId()));
                f.put("conges.destinataire.rh", destinatairesRh.contains(c.email()));
                f.put("conges.destinataire.directionGenerale", destinatairesDg.contains(c.email()));
                f.put("stock.bons.destinataireMailCreation", destinatairesBon.contains(c.email()));
                f.put("rh.dossierEmploye.vueComplete", connexion && droits.peut("rh.dossierEmploye", NiveauDroit.LECTURE));
                f.forEach((fait, vrai) -> {
                    decisionsServices.computeIfAbsent(fait, k -> new TreeSet<>());
                    if (vrai) {
                        decisionsServices.get(fait).add(c.email());
                    }
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
        return new Decisions(decisionsRoutes, decisionsServices);
    }

    private static boolean connexionAcceptee(MyUserDetailsService userDetails, String email) {
        try {
            return userDetails.loadUserByUsername(email).isEnabled();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Adresses qui reçoivent le mail de création d'un bon. Depuis 1k (D14), le service rend les comptes
     * destinataires (une notification chacun, canal EMAIL à l'adresse de connexion) : on lit leur e-mail,
     * la décision comparée reste la même.
     */
    private static Set<String> destinatairesBon(BonMailNotificationService service,
                                                com.example.Pointage_Cleanic.repositories.comptes.CompteRepository comptes) {
        Set<String> emails = new java.util.TreeSet<>();
        comptes.findAllById(service.gestionnaires()).forEach(c -> {
            if (c.email() != null && !c.email().isBlank()) {
                emails.add(c.email().trim().toLowerCase(java.util.Locale.ROOT));
            }
        });
        return emails;
    }
}
