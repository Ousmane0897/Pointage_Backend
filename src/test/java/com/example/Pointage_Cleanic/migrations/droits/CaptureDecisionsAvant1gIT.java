package com.example.Pointage_Cleanic.migrations.droits;

import com.example.Pointage_Cleanic.migrations.droits.JeuComptesAvant.CompteAvant;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.MyUserDetailsService;
import com.example.Pointage_Cleanic.services.parametres.CatalogueListes;
import com.example.Pointage_Cleanic.services.rh.CongeDestinataireService;
import com.example.Pointage_Cleanic.services.rh.CongeIdentiteService;
import com.example.Pointage_Cleanic.services.stockv2.BonMailNotificationService;
import com.example.Pointage_Cleanic.services.stockv2.HabilitationStock;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * <b>Capture, sur le code d'avant 1g, des décisions d'accès</b> du jeu {@link JeuComptesAvant} :
 * le résultat, {@code src/test/resources/migration-1g/decisions-avant.json}, est l'oracle de
 * {@code MigrationDroitsIT} (« les autres comptes gardent exactement leurs décisions d'accès ») et
 * de {@code MigrationDirectriceIT} (tableau avant / après de la Directrice).
 *
 * <p>Joué une fois sur {@code refonte/v3} avant toute modification de 1g, puis retiré quand les
 * classes qu'il interroge ({@code Droits} lot 0, {@code HabilitationStock}…) ont été réécrites : il
 * reste lisible dans l'historique git (commit B0 de 1g).
 *
 * <p>Deux familles de décisions :
 * <ul>
 *   <li><b>routes</b> : l'expression {@code @PreAuthorize} de chaque méthode de contrôleur, évaluée
 *       directement pour chaque compte (aucune requête HTTP, donc pas d'erreur de lecture du corps
 *       qui masquerait le refus), combinée au filtre de connexion (compte désactivé refusé) ;</li>
 *   <li><b>services</b> : les contrôles de rôle écrits dans les services, appelés avec le compte
 *       courant.</li>
 * </ul>
 */
@Disabled("Capture faite le 01/12/2026 sur refonte/v3 (ad2f60b) : la référence decisions-avant.json est figée.")
class CaptureDecisionsAvant1gIT extends SecuriteITBase {

    @Autowired ApplicationContext contexte;
    @Autowired MyUserDetailsService userDetailsService;
    @Autowired Droits droits;
    @Autowired HabilitationStock habilitationStock;
    @Autowired CongeIdentiteService congeIdentite;
    @Autowired CongeDestinataireService congeDestinataires;
    @Autowired BonMailNotificationService bonMail;
    @Autowired CatalogueListes catalogueListes;

    @Test
    void capturer_les_decisions_d_avant_1g() throws Exception {
        JeuComptesAvant.installer(mongoTemplate);
        List<CompteAvant> comptes = JeuComptesAvant.comptes();

        List<OracleRoutes.Route> routes = OracleRoutes.routes(contexte, catalogueListes);
        Map<String, Set<String>> decisionsRoutes = new TreeMap<>();
        Map<String, Set<String>> decisionsServices = new TreeMap<>();

        Set<String> destinatairesBon = destinatairesBon();
        Set<String> destinatairesRh = congeDestinataires.rh();
        Set<String> destinatairesDg = congeDestinataires.directionGenerale();

        for (CompteAvant c : comptes) {
            boolean connexionAcceptee = connexionAcceptee(c.email());
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(c.email(), "x", List.of()));
            try {
                for (OracleRoutes.Route r : routes) {
                    boolean autorise = connexionAcceptee && r.evaluer(contexte);
                    decisionsRoutes.computeIfAbsent(r.cle(), k -> new TreeSet<>());
                    if (autorise) {
                        decisionsRoutes.get(r.cle()).add(c.email());
                    }
                }
                Map<String, Boolean> faits = new TreeMap<>();
                faits.put("connexion.acceptee", connexionAcceptee);
                faits.put("stock.bons.validerRefuserAnnuler", habilitationStock.estSuperAdmin());
                faits.put("stock.inventaires.annuler", habilitationStock.estSuperAdmin());
                faits.put("stock.inventaires.cloturer",
                        habilitationStock.estSuperAdmin() || habilitationStock.estControleurStock());
                faits.put("stock.referentiel.supprimer",
                        habilitationStock.estSuperAdmin() || habilitationStock.estControleurStock());
                faits.put("stock.documents.agirPourTousAuteurs", agitPourTousAuteurs());
                List<?> niveaux = congeIdentite.niveauxValidables();
                faits.put("conges.valider.superieur", niveaux.stream().anyMatch(n -> n.toString().equals("SUPERIEUR")));
                faits.put("conges.valider.rh", niveaux.stream().anyMatch(n -> n.toString().equals("RH")));
                faits.put("conges.valider.directionGenerale",
                        niveaux.stream().anyMatch(n -> n.toString().equals("DIRECTION_GENERALE")));
                faits.put("conges.deposerPourTous", congeIdentite.peutCreerPourAutrui());
                faits.put("conges.lireTout", congeIdentite.perimetreLecture().voitTout());
                faits.put("conges.deposerPourSubordonne",
                        congeIdentite.perimetreDepot().voitEmploye(c.subordonneId()));
                faits.put("conges.destinataire.rh", destinatairesRh.contains(c.email()));
                faits.put("conges.destinataire.directionGenerale", destinatairesDg.contains(c.email()));
                faits.put("stock.bons.destinataireMailCreation", destinatairesBon.contains(c.email()));
                faits.put("rh.dossierEmploye.vueComplete", connexionAcceptee && droits.peut("rh.dossierEmploye"));
                faits.forEach((fait, vrai) -> {
                    decisionsServices.computeIfAbsent(fait, k -> new TreeSet<>());
                    if (vrai) {
                        decisionsServices.get(fait).add(c.email());
                    }
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        }

        Map<String, Object> sortie = new TreeMap<>();
        sortie.put("description", "Décisions d'accès capturées sur refonte/v3 avant 1g "
                + "(CaptureDecisionsAvant1gIT). routes : clé -> comptes autorisés ; "
                + "services : décision -> comptes pour lesquels elle est vraie.");
        sortie.put("comptes", comptes.stream().map(CompteAvant::email).toList());
        sortie.put("routes", decisionsRoutes);
        sortie.put("services", decisionsServices);
        Path cible = Path.of("src/test/resources/migration-1g/decisions-avant.json");
        Files.createDirectories(cible.getParent());
        Files.writeString(cible, new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
                .writeValueAsString(sortie) + "\n");
        org.assertj.core.api.Assertions.assertThat(decisionsRoutes).hasSizeGreaterThan(300);
    }

    private boolean connexionAcceptee(String email) {
        try {
            userDetailsService.loadUserByUsername(email);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean agitPourTousAuteurs() {
        try {
            habilitationStock.exigerCreateurOuControleur("autre.auteur@migration.test", "Capture");
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private Set<String> destinatairesBon() throws Exception {
        Method m = BonMailNotificationService.class.getDeclaredMethod("destinataires");
        m.setAccessible(true);
        return Set.copyOf((Collection<String>) m.invoke(bonMail));
    }
}
