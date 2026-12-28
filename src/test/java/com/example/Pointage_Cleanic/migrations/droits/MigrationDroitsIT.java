package com.example.Pointage_Cleanic.migrations.droits;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.migrations.ArchivageComptesMigration;
import com.example.Pointage_Cleanic.migrations.ComptesMigration;
import com.example.Pointage_Cleanic.migrations.droits.ComparaisonDecisions.Decisions;
import com.example.Pointage_Cleanic.migrations.droits.JeuComptesAvant.CompteAvant;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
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
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>Critère de 1g</b> : la migration 0025 garde exactement les décisions d'accès de chaque compte,
 * sauf celui de la Directrice (super-admin d'avant 1g, devenu DIRECTION + ADMIN : voir
 * {@code MigrationDirectriceIT}).
 *
 * <p>Méthode : le jeu {@link JeuComptesAvant} (15 comptes au format {@code login} +
 * {@code utilisateur}, rôles et drapeaux variés, un compte désactivé, un compte vide, un compte
 * présent seulement dans {@code login}) est migré par le vrai code de la migration ; les décisions
 * recalculées sur le code de 1g sont comparées route par route et décision de service par décision
 * de service à celles capturées sur le code d'avant 1g ({@code decisions-avant.json}).
 *
 * <p>Rapport (nombre de routes et de décisions comparées, écarts, profils MIGRE créés) :
 * {@code build/rapports-1g/migration-droits.txt}.
 */
class MigrationDroitsIT extends SecuriteITBase {

    static final String DIRECTRICE = "directrice@migration.test";

    /**
     * Écarts admis, chacun justifié. Clé : {@code "route|e-mail"} ou {@code "service:fait|e-mail"}.
     */
    /** Point d'arrêt 2 de 1g (02/12, écart 5 sous condition). */
    static final String SANTE_ECRITURE =
            "CDC §14 : données de santé visibles par la RH et la personne seulement. Qui écrit une absence doit "
                    + "voir son type et son motif : l'écriture exige SAISIE sur rh.absences. L'Exploitation "
                    + "(rh.conges sans rh.absences) garde la lecture des absences, sans les champs de santé.";

    static final Map<String, String> ECARTS_ADMIS = Map.ofEntries(
            Map.entry("service:conges.destinataire.rh|orphelin.rh@migration.test",
                    "Compte présent seulement dans « login » avec le rôle RH : l'ancien code lui donnait les droits RH "
                            + "mais ne le notifiait pas (la liste des validateurs RH lisait « utilisateur »). Après 1g, un "
                            + "validateur RH est aussi notifié. Cas sans exemple réel attendu ; la migration le signale "
                            + "dans son rapport (remarque « compte présent seulement dans login »)."),
            Map.entry("POST /api/temps-presences/absences|exploitation@migration.test", SANTE_ECRITURE),
            Map.entry("PUT /api/temps-presences/absences/{id}|exploitation@migration.test", SANTE_ECRITURE),
            Map.entry("DELETE /api/temps-presences/absences/{id}|exploitation@migration.test", SANTE_ECRITURE),
            Map.entry("POST /api/temps-presences/absences/{id}/justificatif|exploitation@migration.test", SANTE_ECRITURE));

    /**
     * Routes retirées après 1g et remplacées (rien ne se supprime) : la route de remplacement doit
     * donner, compte par compte, la même décision que l'ancienne (lot 1 / 1d, puis 1e et 1f).
     */
    static final Map<String, String> ROUTES_REMPLACEES = Map.ofEntries(
            Map.entry("DELETE /api/terrain/sites-clients/{id}", "POST /api/terrain/sites-clients/{id}/desactiver"),
            Map.entry("DELETE /api/stock/produits/{id}", "POST /api/stock/produits/{id}/desactiver"),
            Map.entry("DELETE /api/stock/categories/{id}", "POST /api/stock/categories/{id}/desactiver"),
            Map.entry("DELETE /api/production-chimie/stock-chimie/matieres-premieres/{id}",
                    "POST /api/production-chimie/stock-chimie/matieres-premieres/{id}/desactiver"),
            Map.entry("DELETE /api/terrain/materiel/{id}", "POST /api/terrain/materiel/{id}/desactiver"),
            Map.entry("DELETE /api/terrain/phytosanitaire/produits/{id}",
                    "POST /api/terrain/phytosanitaire/produits/{id}/desactiver"),
            Map.entry("DELETE /api/production-chimie/formats-conditionnement/{id}",
                    "POST /api/production-chimie/formats-conditionnement/{id}/desactiver"),
            Map.entry("DELETE /api/paie/grille-salariale/{id}", "POST /api/paie/grille-salariale/{id}/desactiver"),
            // 1i : un fichier se retire avec un motif, même droit que l'ancien DELETE.
            Map.entry("DELETE /api/gestion-personnel/contrats/{id}/fichier",
                    "POST /api/gestion-personnel/contrats/{id}/fichier/retirer"),
            Map.entry("DELETE /api/production-chimie/stock-chimie/matieres-premieres/{id}/fiche-securite",
                    "POST /api/production-chimie/stock-chimie/matieres-premieres/{id}/fiche-securite/retirer"));

    /**
     * Routes nouvelles qui reprennent une route toujours présente (lot 1 / 1f) : clé = route
     * nouvelle, valeur = route d'avant dont elle doit donner, compte par compte, la même décision.
     * Programmer une version de la grille remplace la modification de sa rémunération par le PUT.
     */
    static final Map<String, String> ROUTES_EQUIVALENTES = Map.of(
            "POST /api/paie/grille-salariale/{id}/versions", "PUT /api/paie/grille-salariale/{id}");

    /**
     * Module retiré sans remplacement route pour route (lot 1 / 1d, conception : suppression du
     * module {@code EmployeComplet}) : ses données sont rapprochées des fiches du Personnel (0032)
     * puis archivées (0033), servies par {@code /api/gestion-personnel/employes}.
     */
    static final String MODULE_SUPPRIME_1D = " /api/employe-complet";

    @Autowired ApplicationContext contexte;
    @Autowired ComptesMigration migration;
    @Autowired ArchivageComptesMigration archivage;
    @Autowired com.example.Pointage_Cleanic.migrations.RevueProfilsMigresMigration revue;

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
    void chaque_compte_garde_ses_decisions_sauf_la_directrice() throws Exception {
        Decisions avant = ComparaisonDecisions.avant();
        Decisions apres = ComparaisonDecisions.apres(contexte);

        List<String> comptes = JeuComptesAvant.comptes().stream().map(CompteAvant::email)
                .filter(e -> !e.equals(DIRECTRICE)).toList();
        Set<String> routesCommunes = new TreeSet<>(avant.routes().keySet());
        routesCommunes.retainAll(apres.routes().keySet());
        Set<String> routesDisparues = new TreeSet<>(avant.routes().keySet());
        routesDisparues.removeAll(apres.routes().keySet());
        Set<String> routesNouvelles = new TreeSet<>(apres.routes().keySet());
        routesNouvelles.removeAll(avant.routes().keySet());

        List<String> ecarts = new ArrayList<>();
        List<String> admis = new ArrayList<>();
        int decisionsRoutes = 0;
        for (String route : routesCommunes) {
            for (String email : comptes) {
                decisionsRoutes++;
                boolean a = avant.effective(route, email);
                boolean b = apres.effective(route, email);
                if (a != b) {
                    classer(route + "|" + email, "avant " + a + ", après " + b, ecarts, admis);
                }
            }
        }
        int decisionsServices = 0;
        for (String fait : avant.services().keySet()) {
            for (String email : comptes) {
                decisionsServices++;
                boolean a = avant.service(fait, email);
                boolean b = apres.service(fait, email);
                if (a != b) {
                    classer("service:" + fait + "|" + email, "avant " + a + ", après " + b, ecarts, admis);
                }
            }
        }
        // Une route disparue n'était ouverte qu'à la Directrice (gestion des comptes, remplacée).
        for (String route : routesDisparues) {
            if (route.contains(MODULE_SUPPRIME_1D)) {
                continue;
            }
            String remplacante = ROUTES_REMPLACEES.get(route);
            if (remplacante != null) {
                assertThat(apres.routes()).as("route de remplacement de " + route).containsKey(remplacante);
                for (String email : comptes) {
                    decisionsRoutes++;
                    boolean a = avant.effective(route, email);
                    boolean b = apres.effective(remplacante, email);
                    if (a != b) {
                        classer(route + " → " + remplacante + "|" + email, "avant " + a + ", après " + b, ecarts, admis);
                    }
                }
                continue;
            }
            for (String email : comptes) {
                if (avant.effective(route, email)) {
                    ecarts.add(route + "|" + email + " : route disparue alors qu'elle était ouverte");
                }
            }
        }

        for (Map.Entry<String, String> e : ROUTES_EQUIVALENTES.entrySet()) {
            assertThat(apres.routes()).as("route nouvelle " + e.getKey()).containsKey(e.getKey());
            assertThat(avant.routes()).as("route d'avant " + e.getValue()).containsKey(e.getValue());
            for (String email : comptes) {
                decisionsRoutes++;
                boolean a = avant.effective(e.getValue(), email);
                boolean b = apres.effective(e.getKey(), email);
                if (a != b) {
                    classer(e.getValue() + " ≡ " + e.getKey() + "|" + email, "avant " + a + ", après " + b, ecarts, admis);
                }
            }
        }

        StringBuilder rapport = new StringBuilder()
                .append("MigrationDroitsIT (lot 1 / 1g)\n")
                .append("Comptes comparés (hors Directrice) : ").append(comptes.size()).append('\n')
                .append("Routes comparées : ").append(routesCommunes.size()).append('\n')
                .append("Décisions de route comparées : ").append(decisionsRoutes).append('\n')
                .append("Décisions de service comparées : ").append(decisionsServices).append('\n')
                .append("Routes disparues (avant seulement) : ").append(routesDisparues).append('\n')
                .append("Routes nouvelles (après seulement, hors comparaison) : ").append(routesNouvelles.size())
                .append(' ').append(routesNouvelles).append('\n')
                .append("Écarts admis : ").append(admis.size()).append('\n');
        admis.forEach(a -> rapport.append("  - ").append(a).append('\n'));
        rapport.append("Écarts non admis : ").append(ecarts.size()).append('\n');
        ecarts.forEach(e -> rapport.append("  - ").append(e).append('\n'));
        rapport.append("\nProfils MIGRE créés sur le jeu :\n");
        for (Profil p : mongoTemplate.find(new Query(Criteria.where("origine").is(Profil.ORIGINE_MIGRATION)), Profil.class)) {
            List<String> porteurs = mongoTemplate.find(new Query(Criteria.where("profilIds").is(p.getId())), Compte.class)
                    .stream().map(Compte::email).sorted().toList();
            rapport.append("  ").append(p.getCode()).append(" : sensibles ").append(new TreeSet<>(p.getDroitsSensibles()))
                    .append(" ; comptes ").append(porteurs).append(" ; droits ").append(p.droitsParCle()).append('\n');
        }
        Document rapportMigration = mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(ComptesMigration.ID))
                .with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "le")),
                Document.class, "migration_rapports");
        rapport.append("\nRapport de la migration 0025 : ").append(rapportMigration == null ? "absent" : rapportMigration.toJson()).append('\n');
        Path sortie = Path.of("build/rapports-1g/migration-droits.txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, rapport.toString());

        assertThat(routesCommunes).as("routes comparées").hasSizeGreaterThan(400);
        assertThat(ecarts).as("décisions changées par la migration (voir " + sortie + ")").isEmpty();
    }

    @Test
    void anciennes_collections_archivees_et_comptes_crees() {
        assertThat(mongoTemplate.collectionExists("login")).isFalse();
        assertThat(mongoTemplate.collectionExists("utilisateur")).isFalse();
        assertThat(mongoTemplate.getCollection("archive_login").countDocuments()).isEqualTo(15);
        assertThat(mongoTemplate.getCollection("archive_utilisateur").countDocuments()).isEqualTo(13);
        for (CompteAvant c : JeuComptesAvant.comptes()) {
            Compte compte = mongoTemplate.findById(c.id(), Compte.class);
            assertThat(compte).as(c.email()).isNotNull();
            assertThat(compte.email()).isEqualTo(c.email());
            assertThat(compte.getPerimetre().tousLesSites()).as("périmètre vide = tous les sites (C6)").isTrue();
            assertThat(compte.getEmployeId()).as("rattaché à sa fiche").isEqualTo(c.dossierId());
            assertThat(compte.isActif()).isEqualTo(c.actif());
        }
        Compte directrice = mongoTemplate.findOne(new Query(Criteria.where("identifiants.email").is(DIRECTRICE)), Compte.class);
        assertThat(directrice.getProfilIds()).containsExactlyInAnyOrder(
                profil(Profil.DIRECTION).getId(), profil(Profil.ADMIN).getId());
        assertThat(mongoTemplate.exists(new Query(Criteria.where("code").is("MIGRE-SUPERADMIN")), Profil.class))
                .as("aucun profil transitoire").isFalse();
    }

    /**
     * Décision du 10/12 : tous les comptes migrés, Directrice comprise, choisissent un nouveau mot
     * de passe à leur première connexion en V3, même ceux qui portaient {@code mustChangePassword =
     * false} avant (le jeu en contient).
     */
    @Test
    void tous_les_comptes_migres_doivent_changer_leur_mot_de_passe() {
        assertThat(JeuComptesAvant.comptes()).as("le jeu contient des comptes à false").isNotEmpty();
        for (CompteAvant c : JeuComptesAvant.comptes()) {
            Compte compte = mongoTemplate.findById(c.id(), Compte.class);
            assertThat(compte.isMustChangePassword()).as(c.email()).isTrue();
        }
        assertThat(mongoTemplate.findOne(new Query(Criteria.where("identifiants.email").is(DIRECTRICE)), Compte.class)
                .isMustChangePassword()).as("Directrice comprise").isTrue();
        Document rapport = mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(ComptesMigration.ID))
                .with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "le")),
                Document.class, "migration_rapports");
        Document comptages = rapport.get("comptages", Document.class);
        assertThat(comptages.getInteger("motDePasseAChanger")).isEqualTo(comptages.getInteger("comptesCrees"));
    }

    @Test
    void la_migration_est_rejouable_sans_effet() {
        long comptes = mongoTemplate.count(new Query(), Compte.class);
        long profils = mongoTemplate.count(new Query(), Profil.class);
        migration.executer();
        archivage.executer();
        assertThat(mongoTemplate.count(new Query(), Compte.class)).isEqualTo(comptes);
        assertThat(mongoTemplate.count(new Query(), Profil.class)).isEqualTo(profils);
    }

    /**
     * Rapport de revue des MIGRE-* (point d'arrêt 2 du 02/12, ChangeUnit 0028) : chaque profil migré,
     * ses comptes, ses droits sensibles et le profil standard le plus proche. Écrit aussi dans
     * {@code build/rapports-1g/revue-profils-migres.txt}.
     */
    @Test
    void rapport_de_revue_des_profils_migres() throws Exception {
        List<Document> lignes = revue.lignes();
        StringBuilder r = new StringBuilder("Revue des profils MIGRE-* (ChangeUnit 0028)\n\n");
        for (Document l : lignes) {
            r.append(l.getString("code")).append('\n')
                    .append("  comptes : ").append(l.get("comptes")).append('\n')
                    .append("  droits sensibles : ").append(l.get("droitsSensibles")).append('\n')
                    .append("  profil standard le plus proche : ").append(l.getString("profilStandardLePlusProche"))
                    .append(" (distance ").append(l.get("distance")).append(")\n")
                    .append("  sensibles en trop : ").append(l.get("sensiblesEnTrop"))
                    .append(" ; en moins : ").append(l.get("sensiblesEnMoins")).append('\n')
                    .append("  sous-rubriques en trop : ").append(json(l.get("sousRubriquesEnTrop"))).append('\n')
                    .append("  sous-rubriques en moins : ").append(json(l.get("sousRubriquesEnMoins"))).append('\n');
        }
        Path sortie = Path.of("build/rapports-1g/revue-profils-migres.txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, r.toString());

        long migres = mongoTemplate.count(new Query(Criteria.where("origine").is(Profil.ORIGINE_MIGRATION)), Profil.class);
        assertThat(lignes).hasSize((int) migres).isNotEmpty();
        // null : aucun profil standard ne partage de sous-rubrique (revue manuelle).
        assertThat(lignes).allSatisfy(l -> assertThat(l.getString("profilStandardLePlusProche"))
                .isNotIn(Profil.DIRECTION, Profil.ADMIN));
        Document magasinier = lignes.stream()
                .filter(l -> l.getList("comptes", String.class).contains("magasinier@migration.test"))
                .findFirst().orElseThrow();
        assertThat(magasinier.getString("profilStandardLePlusProche")).isEqualTo("MAGASINIER");
        assertThat(magasinier.getList("sensiblesEnTrop", String.class)).contains("CA_SITES", "PRIX_ACHAT");
    }

    private static String json(Object o) {
        return o instanceof Document d ? d.toJson() : "-";
    }

    private static void classer(String cle, String detail, List<String> ecarts, List<String> admis) {
        String justification = ECARTS_ADMIS.get(cle);
        if (justification != null) {
            admis.add(cle + " (" + detail + ") : " + justification);
        } else {
            ecarts.add(cle + " (" + detail + ")");
        }
    }
}
