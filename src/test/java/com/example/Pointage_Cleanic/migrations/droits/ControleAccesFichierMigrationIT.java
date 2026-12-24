package com.example.Pointage_Cleanic.migrations.droits;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.migrations.ArchivageComptesMigration;
import com.example.Pointage_Cleanic.migrations.ComptesMigration;
import com.example.Pointage_Cleanic.migrations.droits.ComparaisonDecisions.Decisions;
import com.example.Pointage_Cleanic.migrations.droits.JeuComptesAvant.CompteAvant;
import com.example.Pointage_Cleanic.services.MyUserDetailsService;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier;
import com.example.Pointage_Cleanic.security.fichiers.ControleAccesFichier.Action;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier.*;
import static com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>Critère de 1i (B7)</b> : le registre {@link ControleAccesFichier} ne change la décision d'aucun
 * compte migré par rapport à la route de flux ou d'écriture d'avant 1i, hors écarts admis.
 *
 * <p>Les routes {@code /api/fichiers} portent {@code @droits.connecte()} et la décision est prise par
 * le registre : {@code MigrationDroitsIT}, qui évalue les annotations, ne peut pas les juger. Ici, sur
 * le même jeu de 15 comptes migrés ({@link JeuComptesAvant}, Directrice exclue comme dans
 * {@code MigrationDroitsIT}), pour chaque type de propriétaire, catégorie et action (lire, déposer,
 * retirer), la décision réelle du registre ({@code exiger}, propriétaire en base : périmètre, périmètre
 * des congés et santé compris) est comparée à la décision effective d'avant 1i
 * ({@code decisions-avant.json}) de la route équivalente ({@link #EQUIVALENCES}), complétée du
 * contrôle de service qui s'y appliquait (périmètre des congés pour le justificatif).
 *
 * <p>Propriétaires : documents construits pour le test, rattachés à un employé et un site sans lien
 * avec les comptes du jeu (aucun compte n'est la personne ni son supérieur). Rapport :
 * {@code build/rapports-1i/controle-acces-fichiers.txt}.
 */
class ControleAccesFichierMigrationIT extends SecuriteITBase {

    /** Route d'avant 1i et, s'il y en a un, contrôle de service qui s'ajoutait à son annotation. */
    record Avant(String route, String service) {
        static Avant route(String route) {
            return new Avant(route, null);
        }
    }

    record Cle(TypeProprietaireFichier type, CategorieFichier categorie, Action action) {
        @Override
        public String toString() {
            return type + "/" + categorie + "/" + action;
        }
    }

    private static final String EMPLOYES = "/api/gestion-personnel/employes/{id}";
    private static final String CONGES_LIRE_TOUT = "conges.lireTout";

    /** Équivalences « (type, catégorie, action) → route d'avant 1i » (table du plan, §5). */
    static final Map<Cle, Avant> EQUIVALENCES = equivalences();

    /**
     * Écarts admis, chacun justifié. Clé : {@code "TYPE/CATEGORIE/ACTION|e-mail"}. Vide au 24/12 : sur
     * ce jeu, aucun compte migré ne change de décision (les écarts admis du 22/12, périmètre et sanctions,
     * ne s'y manifestent pas : comptes migrés sur tous les sites, droits des sanctions inchangés).
     */
    static final Map<String, String> ECARTS_ADMIS = Map.of();

    private static Map<Cle, Avant> equivalences() {
        Map<Cle, Avant> m = new java.util.LinkedHashMap<>();
        ecriture(m, DOSSIER_EMPLOYE, PHOTO, "PUT " + EMPLOYES, "PUT " + EMPLOYES);
        m.put(new Cle(DOSSIER_EMPLOYE, PHOTO, Action.LIRE), Avant.route("GET " + EMPLOYES + "/photo"));
        ecriture(m, DOSSIER_EMPLOYE, AUTRE, "PUT " + EMPLOYES, "PUT " + EMPLOYES);
        m.put(new Cle(DOSSIER_EMPLOYE, AUTRE, Action.LIRE), new Avant("GET " + EMPLOYES, "rh.dossierEmploye.vueComplete"));
        m.put(new Cle(CONTRAT_RH, CONTRAT, Action.LIRE), Avant.route("GET /api/gestion-personnel/contrats/{id}/fichier"));
        ecriture(m, CONTRAT_RH, CONTRAT, "PUT /api/gestion-personnel/contrats/{id}",
                "DELETE /api/gestion-personnel/contrats/{id}/fichier");
        m.put(new Cle(DOCUMENT_EMPLOYE, DOCUMENT_RH, Action.LIRE),
                Avant.route("GET /api/gestion-personnel/documents/{id}/telecharger"));
        ecriture(m, DOCUMENT_EMPLOYE, DOCUMENT_RH, "POST /api/gestion-personnel/documents",
                "PUT /api/gestion-personnel/documents/{id}");
        String justificatif = "/api/temps-presences/absences/{id}/justificatif";
        m.put(new Cle(ABSENCE, JUSTIFICATIF, Action.LIRE), new Avant("GET " + justificatif, CONGES_LIRE_TOUT));
        m.put(new Cle(ABSENCE, JUSTIFICATIF, Action.DEPOSER), new Avant("POST " + justificatif, CONGES_LIRE_TOUT));
        m.put(new Cle(ABSENCE, JUSTIFICATIF, Action.RETIRER), new Avant("POST " + justificatif, CONGES_LIRE_TOUT));
        m.put(new Cle(SANCTION, PIECE_SANCTION, Action.LIRE), Avant.route("GET /api/developpement-rh/sanctions/{id}"));
        ecriture(m, SANCTION, PIECE_SANCTION, "PUT /api/developpement-rh/sanctions/{id}",
                "PUT /api/developpement-rh/sanctions/{id}");
        String produit = "/api/stock/produits/{id}";
        m.put(new Cle(ARTICLE, PHOTO, Action.LIRE), Avant.route("GET " + produit + "/photo"));
        m.put(new Cle(ARTICLE, FICHE_TECHNIQUE, Action.LIRE), Avant.route("GET " + produit + "/fiche-technique"));
        m.put(new Cle(ARTICLE, AUTRE, Action.LIRE), Avant.route("GET " + produit));
        for (CategorieFichier c : List.of(PHOTO, FICHE_TECHNIQUE, AUTRE)) {
            ecriture(m, ARTICLE, c, "PUT " + produit, "PUT " + produit);
        }
        String mp = "/api/production-chimie/stock-chimie/matieres-premieres/{id}";
        m.put(new Cle(MATIERE_PREMIERE, FDS, Action.LIRE), Avant.route("GET " + mp + "/fiche-securite"));
        ecriture(m, MATIERE_PREMIERE, FDS, "PUT " + mp, "DELETE " + mp + "/fiche-securite");
        String controle = "/api/production-chimie/controle-qualite/controles";
        m.put(new Cle(CONTROLE_CHIMIE, PHOTO, Action.LIRE), Avant.route("GET " + controle + "/{id}/photos/{index}"));
        ecriture(m, CONTROLE_CHIMIE, PHOTO, "POST " + controle, "POST " + controle);
        String controleTerrain = "/api/terrain/controles-terrain";
        m.put(new Cle(CONTROLE_TERRAIN, PHOTO, Action.LIRE), Avant.route("GET " + controleTerrain + "/{id}/photos/{index}"));
        ecriture(m, CONTROLE_TERRAIN, PHOTO, "POST " + controleTerrain, "POST " + controleTerrain);
        String intervention = "/api/terrain/interventions/{id}";
        m.put(new Cle(INTERVENTION, PHOTO, Action.LIRE), Avant.route("GET " + intervention + "/photos/{index}"));
        m.put(new Cle(INTERVENTION, SIGNATURE, Action.LIRE), Avant.route("GET " + intervention + "/pdf"));
        for (CategorieFichier c : List.of(PHOTO, SIGNATURE)) {
            ecriture(m, INTERVENTION, c, "PUT " + intervention, "PUT " + intervention);
        }
        String site = "/api/terrain/sites-clients/{id}";
        m.put(new Cle(SITE_CLIENT, CAHIER_DES_CHARGES, Action.LIRE), Avant.route("GET " + site + "/cahier-charges"));
        ecriture(m, SITE_CLIENT, CAHIER_DES_CHARGES, "PUT " + site, "PUT " + site);
        return m;
    }

    private static void ecriture(Map<Cle, Avant> m, TypeProprietaireFichier t, CategorieFichier c, String deposer,
                                 String retirer) {
        m.put(new Cle(t, c, Action.DEPOSER), Avant.route(deposer));
        m.put(new Cle(t, c, Action.RETIRER), Avant.route(retirer));
    }

    @Autowired ComptesMigration migration;
    @Autowired ArchivageComptesMigration archivage;
    @Autowired ControleAccesFichier controle;
    @Autowired MyUserDetailsService userDetails;

    private final String employe = new ObjectId().toHexString();
    private final String site = new ObjectId().toHexString();
    private final Map<TypeProprietaireFichier, String> proprietaires = new EnumMap<>(TypeProprietaireFichier.class);

    @BeforeEach
    void migrerLeJeuEtCreerLesProprietaires() {
        List<String> emails = JeuComptesAvant.comptes().stream().map(CompteAvant::email).toList();
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").in(emails)), Compte.class);
        List<Object> ids = new ArrayList<>();
        JeuComptesAvant.comptes().forEach(c -> ids.add(new ObjectId(c.id())));
        mongoTemplate.remove(new Query(Criteria.where("_id").in(ids)), Compte.class);
        mongoTemplate.remove(new Query(Criteria.where("origine").is(Profil.ORIGINE_MIGRATION)), Profil.class);
        mongoTemplate.dropCollection("archive_login");
        mongoTemplate.dropCollection("archive_utilisateur");
        JeuComptesAvant.installer(mongoTemplate);
        migration.executer();
        archivage.executer();
        serviceDroits.invaliderTout();

        inserer(DOSSIER_EMPLOYE, new Document("_id", new ObjectId(employe)).append("matricule", "ORACLE-1I")
                .append("affectations", List.of(new Document("siteId", site))));
        inserer(SITE_CLIENT, new Document("_id", new ObjectId(site)).append("code", "ORACLE-1I"));
        for (TypeProprietaireFichier t : List.of(CONTRAT_RH, DOCUMENT_EMPLOYE, ABSENCE, SANCTION)) {
            inserer(t, new Document("_id", new ObjectId()).append("employeId", employe));
        }
        for (TypeProprietaireFichier t : List.of(ARTICLE, MATIERE_PREMIERE, CONTROLE_CHIMIE)) {
            inserer(t, new Document("_id", new ObjectId()));
        }
        for (TypeProprietaireFichier t : List.of(CONTROLE_TERRAIN, INTERVENTION)) {
            inserer(t, new Document("_id", new ObjectId()).append("siteId", site));
        }
    }

    private void inserer(TypeProprietaireFichier type, Document d) {
        mongoTemplate.getCollection(ControleAccesFichier.collection(type)).insertOne(d);
        proprietaires.put(type, d.getObjectId("_id").toHexString());
    }

    @AfterEach
    void menage() {
        proprietaires.forEach((t, id) -> mongoTemplate.getCollection(ControleAccesFichier.collection(t))
                .deleteOne(new Document("_id", new ObjectId(id))));
    }

    @Test
    void le_registre_garde_les_decisions_des_routes_d_avant_pour_chaque_compte_migre() throws Exception {
        assertThat(EQUIVALENCES.keySet().stream().map(Cle::type).distinct())
                .as("tous les types de propriétaire").containsExactlyInAnyOrder(TypeProprietaireFichier.values());
        for (TypeProprietaireFichier t : TypeProprietaireFichier.values()) {
            for (CategorieFichier c : ControleAccesFichier.categories(t)) {
                for (Action a : Action.values()) {
                    assertThat(EQUIVALENCES).as("équivalence de " + t + "/" + c + "/" + a).containsKey(new Cle(t, c, a));
                }
            }
        }
        Decisions avant = ComparaisonDecisions.avant();
        List<String> comptes = JeuComptesAvant.comptes().stream().map(CompteAvant::email)
                .filter(e -> !e.equals(MigrationDroitsIT.DIRECTRICE)).toList();

        List<String> ecarts = new ArrayList<>();
        List<String> admis = new ArrayList<>();
        int decisions = 0;
        int accordees = 0;
        java.util.Set<Cle> clesAccordees = new java.util.HashSet<>();
        java.util.Set<Cle> clesRefusees = new java.util.HashSet<>();
        for (String email : comptes) {
            boolean connexion = connexionAcceptee(email);
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(email, "x", List.of()));
            try {
                for (Map.Entry<Cle, Avant> e : EQUIVALENCES.entrySet()) {
                    Cle cle = e.getKey();
                    Avant av = e.getValue();
                    assertThat(avant.routes()).as("route d'avant " + av.route()).containsKey(av.route());
                    decisions++;
                    boolean a = avant.effective(av.route(), email) && (av.service() == null || avant.service(av.service(), email));
                    boolean b = connexion && autorise(cle);
                    if (b) {
                        accordees++;
                        clesAccordees.add(cle);
                    } else {
                        clesRefusees.add(cle);
                    }
                    if (a != b) {
                        String id = cle + "|" + email;
                        String detail = id + " (avant " + a + " par " + av.route()
                                + (av.service() == null ? "" : " + " + av.service()) + ", après " + b + ")";
                        String justification = ECARTS_ADMIS.get(id);
                        if (justification != null) {
                            admis.add(detail + " : " + justification);
                        } else {
                            ecarts.add(detail);
                        }
                    }
                }
            } finally {
                SecurityContextHolder.clearContext();
            }
        }

        StringBuilder rapport = new StringBuilder("ControleAccesFichierMigrationIT (lot 1 / 1i, B7)\n")
                .append("Comptes comparés (hors Directrice) : ").append(comptes.size()).append('\n')
                .append("Équivalences (type/catégorie/action) : ").append(EQUIVALENCES.size()).append('\n')
                .append("Décisions comparées : ").append(decisions).append(" (dont ").append(accordees)
                .append(" accordées)\n")
                .append("Écarts admis : ").append(admis.size()).append('\n');
        admis.forEach(a -> rapport.append("  - ").append(a).append('\n'));
        rapport.append("Écarts non admis : ").append(ecarts.size()).append('\n');
        ecarts.forEach(e -> rapport.append("  - ").append(e).append('\n'));
        Path sortie = Path.of("build/rapports-1i/controle-acces-fichiers.txt");
        Files.createDirectories(sortie.getParent());
        Files.writeString(sortie, rapport.toString());

        assertThat(ecarts).as("décisions changées par le registre (voir " + sortie + ")").isEmpty();
        // L'oracle n'est pas dégénéré : chaque équivalence est accordée à au moins un compte et refusée
        // à au moins un autre (jeu varié, un compte désactivé, un compte vide).
        assertThat(clesAccordees).as("équivalences accordées à quelqu'un").containsAll(EQUIVALENCES.keySet());
        assertThat(clesRefusees).as("équivalences refusées à quelqu'un").containsAll(EQUIVALENCES.keySet());
    }

    /** Décision réelle du registre, propriétaire en base. */
    private boolean autorise(Cle cle) {
        try {
            controle.exiger(cle.type(), proprietaires.get(cle.type()), cle.categorie(), cle.action());
            return true;
        } catch (org.springframework.security.access.AccessDeniedException
                 | com.example.Pointage_Cleanic.exception.ResourceNotFoundException e) {
            return false;
        }
    }

    private boolean connexionAcceptee(String email) {
        try {
            return userDetails.loadUserByUsername(email).isEnabled();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
