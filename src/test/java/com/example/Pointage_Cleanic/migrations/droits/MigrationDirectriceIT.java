package com.example.Pointage_Cleanic.migrations.droits;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.migrations.ArchivageComptesMigration;
import com.example.Pointage_Cleanic.migrations.ComptesMigration;
import com.example.Pointage_Cleanic.migrations.droits.ComparaisonDecisions.Decisions;
import com.example.Pointage_Cleanic.migrations.droits.JeuComptesAvant.CompteAvant;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>Décision C1 du 01/12</b> : la Directrice (super-admin d'avant 1g, DIRECTION + ADMIN après) ne
 * perd <b>aucune décision métier</b>. Comparaison route par route et décision par décision du
 * super-admin d'avant et du compte migré.
 *
 * <p>Seules différences admises : celles qu'impose le CDC, listées dans
 * {@link #DIFFERENCES_IMPOSEES_PAR_LE_CDC}. Une seule règle s'applique aujourd'hui : CDC §13,
 * Direction Générale « Tout, en lecture. Validation finale. » — la Directrice ne fait plus la
 * <b>saisie</b> courante des modules (création ou modification d'une fiche ou d'une pièce hors
 * décision). Restent interdits par le test : perdre une lecture (GET), perdre une route de décision
 * (valider, refuser, annuler, clôturer…), perdre une décision de service.
 *
 * <p>Tableau complet : {@code build/rapports-1g/directrice-avant-apres.txt}.
 */
class MigrationDirectriceIT extends SecuriteITBase {

    static final String DIRECTRICE = MigrationDroitsIT.DIRECTRICE;

    /** Règles du CDC qui justifient une différence (une différence doit relever de l'une d'elles). */
    static final Map<String, String> DIFFERENCES_IMPOSEES_PAR_LE_CDC = Map.of(
            "SAISIE_HORS_DECISION",
            "CDC §13 : Direction Générale « Tout, en lecture. Validation finale. » ; la saisie courante "
                    + "(création, modification) revient aux profils des modules.");

    static final Pattern DECISION = Pattern.compile(
            "/(valider|refuser|approuver|annuler|cloture|cloturer|decider|validation|valides?)(/|$|\\?)");

    @Autowired ApplicationContext contexte;
    @Autowired ComptesMigration migration;
    @Autowired ArchivageComptesMigration archivage;

    @BeforeEach
    void migrerLeJeu() {
        List<String> emails = JeuComptesAvant.comptes().stream().map(CompteAvant::email).toList();
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").in(emails)), Compte.class);
        List<Object> ids = new ArrayList<>();
        JeuComptesAvant.comptes().forEach(c -> ids.add(new org.bson.types.ObjectId(c.id())));
        mongoTemplate.remove(new Query(Criteria.where("_id").in(ids)), Compte.class);
        mongoTemplate.remove(new Query(Criteria.where("origine").is(Profil.ORIGINE_MIGRATION)), Profil.class);
        mongoTemplate.dropCollection("archive_login");
        mongoTemplate.dropCollection("archive_utilisateur");
        JeuComptesAvant.installer(mongoTemplate);
        migration.executer();
        archivage.executer();
        serviceDroits.invaliderTout();
    }

    @Test
    void la_directrice_ne_perd_aucune_decision_metier() throws Exception {
        Decisions avant = ComparaisonDecisions.avant();
        Decisions apres = ComparaisonDecisions.apres(contexte);

        Set<String> communes = new TreeSet<>(avant.routes().keySet());
        communes.retainAll(apres.routes().keySet());

        Map<String, String> admises = new TreeMap<>();
        List<String> interdites = new ArrayList<>();
        int conservees = 0;
        for (String route : communes) {
            boolean a = avant.effective(route, DIRECTRICE);
            boolean b = apres.effective(route, DIRECTRICE);
            if (a == b) {
                if (a) {
                    conservees++;
                }
                continue;
            }
            if (!a) {
                interdites.add(route + " : gagnée (avant refusée)");
                continue;
            }
            String verbe = route.substring(0, route.indexOf(' '));
            if (verbe.equals("GET") || verbe.equals("HEAD")) {
                interdites.add(route + " : lecture perdue");
            } else if (DECISION.matcher(ComparaisonDecisions.sansArgument(route)).find()) {
                interdites.add(route + " : décision perdue");
            } else {
                admises.put(route, "SAISIE_HORS_DECISION");
            }
        }
        List<String> servicesPerdus = new ArrayList<>();
        Map<String, String> services = new TreeMap<>();
        for (String fait : avant.services().keySet()) {
            boolean a = avant.service(fait, DIRECTRICE);
            boolean b = apres.service(fait, DIRECTRICE);
            services.put(fait, (a ? "oui" : "non") + " → " + (b ? "oui" : "non"));
            if (a && !b) {
                servicesPerdus.add(fait);
            }
        }
        Set<String> disparues = new TreeSet<>(avant.routes().keySet());
        disparues.removeAll(apres.routes().keySet());
        Set<String> nouvellesOuvertes = new TreeSet<>();
        for (String route : apres.routes().keySet()) {
            if (!avant.routes().containsKey(route) && apres.effective(route, DIRECTRICE)) {
                nouvellesOuvertes.add(route);
            }
        }

        StringBuilder r = new StringBuilder("Directrice : super-admin d'avant 1g → DIRECTION + ADMIN (MigrationDirectriceIT)\n\n");
        r.append("Routes comparées : ").append(communes.size()).append('\n');
        r.append("Routes autorisées avant et après : ").append(conservees).append('\n');
        r.append("Différences admises (règle du CDC) : ").append(admises.size()).append('\n');
        r.append("Différences interdites : ").append(interdites.size()).append('\n');
        r.append("\nDécisions de service (avant → après) :\n");
        services.forEach((f, v) -> r.append("  ").append(f).append(" : ").append(v).append('\n'));
        r.append("\nRoutes retirées par 1g (remplacées) : ").append(disparues).append('\n');
        r.append("Nouvelles routes ouvertes à la Directrice : ").append(nouvellesOuvertes).append('\n');
        r.append("\nDifférences admises, une par route (autorisée avant, refusée après) :\n");
        admises.forEach((route, regle) -> r.append("  ").append(route).append(" — ").append(regle).append('\n'));
        r.append("\nRègles :\n");
        DIFFERENCES_IMPOSEES_PAR_LE_CDC.forEach((k, v) -> r.append("  ").append(k).append(" : ").append(v).append('\n'));
        r.append("\nDifférences interdites :\n");
        interdites.forEach(i -> r.append("  ").append(i).append('\n'));
        Path sortie = Path.of("build/rapports-1g/directrice-avant-apres.txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, r.toString());

        assertThat(interdites).as("différences non imposées par le CDC (voir " + sortie + ")").isEmpty();
        assertThat(servicesPerdus).as("décisions de service perdues").isEmpty();
        assertThat(nouvellesOuvertes).as("la gestion des comptes reste ouverte à la Directrice (ADMIN)")
                .contains("GET /api/parametres/comptes", "POST /api/parametres/comptes",
                        "GET /api/parametres/profils", "GET /api/parametres/journal-acces");
    }

    /**
     * CDC §6.4 : une alerte Terrain non prise en charge « remonte à la Direction » au bout de trente
     * minutes, et le délai mesuré va jusqu'à « la première action du destinataire ». La Directrice
     * traite et justifie une alerte escaladée à son niveau (point d'arrêt 2 de 1g, 02/12 :
     * {@code terrain.alertes} en SAISIE pour DIRECTION, ChangeUnit 0027).
     */
    @Test
    void la_directrice_traite_et_justifie_une_alerte_escaladee() throws Exception {
        Decisions avant = ComparaisonDecisions.avant();
        Decisions apres = ComparaisonDecisions.apres(contexte);
        for (String route : List.of("POST /api/terrain/alertes/{id}/traiter", "POST /api/terrain/alertes/{id}/justifier")) {
            assertThat(avant.effective(route, DIRECTRICE)).as(route + " avant").isTrue();
            assertThat(apres.effective(route, DIRECTRICE)).as(route + " après").isTrue();
        }

        String jeton = jeton(mongoTemplate.findOne(
                new Query(Criteria.where("identifiants.email").is(DIRECTRICE)), Compte.class));
        for (String action : List.of("traiter", "justifier")) {
            com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain alerte = mongoTemplate.save(
                    com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain.builder()
                            .type(com.example.Pointage_Cleanic.Enum.terrain.TypeAlerteTerrain.values()[0])
                            .niveauActuel(com.example.Pointage_Cleanic.Enum.terrain.NiveauEscalade.DIRECTION_GENERALE)
                            .statut(com.example.Pointage_Cleanic.Enum.terrain.StatutAlerte.ESCALADEE)
                            .employeNom("Agent escalade").siteNom("Site escalade")
                            .dateEvenement(java.time.LocalDateTime.now().minusMinutes(45))
                            .dateDetection(java.time.LocalDateTime.now().minusMinutes(45))
                            .build());
            var reponse = mockMvc.perform(avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .post("/api/terrain/alertes/" + alerte.getId() + "/" + action)
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                            .content("{\"commentaire\":\"Pris en charge par la Direction\",\"motif\":\"Agent malade, prévenu\"}"),
                    jeton)).andReturn().getResponse();
            assertThat(reponse.getStatus()).as(action + " " + reponse.getContentAsString()).isEqualTo(200);
            com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain lue = mongoTemplate.findById(
                    alerte.getId(), com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain.class);
            assertThat(lue.getStatut()).isEqualTo(action.equals("traiter")
                    ? com.example.Pointage_Cleanic.Enum.terrain.StatutAlerte.TRAITEE
                    : com.example.Pointage_Cleanic.Enum.terrain.StatutAlerte.JUSTIFIEE);
            mongoTemplate.remove(lue);
        }
    }
}
