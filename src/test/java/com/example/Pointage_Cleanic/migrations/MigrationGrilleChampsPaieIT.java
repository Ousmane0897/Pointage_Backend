package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementGrilleRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementGrilleRequest.Action;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementGrilleDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.rh.RapprochementGrilleService;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.io.BufferedReader;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migration 0052 (champs de paie personnels d'une grille, lot 1 / 1f, correction du 17/12) sur des
 * jeux construits : aucune application sans décision ; RIB et banque recopiés à un seul employé actif
 * (409 {@code PLUSIEURS_EMPLOYES} sinon) ; valeur déjà présente jamais remplacée ({@code CONFLIT_CHAMP}) ;
 * IPRES/CSS : {@code EMPLOYE} refusé, {@code EMPLOYEUR} accepté ; décisions de l'écran (auditées, valeurs
 * masquées) et du fichier ; ordre réel des ChangeUnits 0051, 0052 puis 0053 avec un fichier de décisions
 * déjà présent au premier démarrage ; rejeu sans effet.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class MigrationGrilleChampsPaieIT extends MongoTestContainer {

    private static final String GRILLES = GrilleVersionsMigration.COLLECTION;
    private static final String EMPLOYES = EmployesModePaiementMigration.COLLECTION;
    private static final String IPRES = DefinitionsParametres.Entreprise.NUMERO_IPRES_EMPLOYEUR;
    private static final String CSS = DefinitionsParametres.Entreprise.NUMERO_CSS_EMPLOYEUR;
    private static final LocalDate DEBUT = LocalDate.of(2000, 1, 1);

    @Autowired private GrilleVersionsMigration grilles;
    @Autowired private GrilleChampsPaieMigration paie;
    @Autowired private EmployesModePaiementMigration employes;
    @Autowired private RapprochementGrilleService ecran;
    @Autowired private ParametreService parametreService;
    @Autowired private MongoTemplate mongoTemplate;

    @BeforeEach
    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(GRILLES).deleteMany(new Document("code", new Document("$regex", "^MGCP-")));
        mongoTemplate.getCollection(EMPLOYES).deleteMany(new Document("matricule", new Document("$regex", "^MGCP-")));
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.GRILLE_CHAMP_PAIE)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("cle").in(IPRES, CSS)), Parametre.class);
        parametreService.invalider(IPRES);
        parametreService.invalider(CSS);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").in(GrilleVersionsMigration.ID,
                GrilleChampsPaieMigration.ID, EmployesModePaiementMigration.ID)), RapportMigration.COLLECTION);
    }

    @Test
    void sans_decision_un_cas_par_valeur_rien_applique_et_rejeu_sans_effet() {
        ObjectId g = grille("MGCP-G1", new Document("numeroIpres", "IPRES-G1").append("rib", "SN-RIB-G1").append("banque", " "));
        ObjectId a1 = employe("MGCP-1", "MGCP-G1", "ACTIF", new Document());
        ObjectId a2 = employe("MGCP-2", "MGCP-G1", "SUSPENDU", new Document());
        employe("MGCP-3", "MGCP-G1", "SORTI", new Document());
        grilles.executer();

        paie.executer(Map.of());

        List<Rapprochement> cas = cas();
        assertThat(cas).extracting(Rapprochement::getObjetId)
                .containsExactlyInAnyOrder(g.toHexString() + ":numeroIpres", g.toHexString() + ":rib");
        assertThat(cas).allSatisfy(r -> {
            assertThat(r.getMotif()).isEqualTo(GrilleChampsPaieMigration.CHAMP_PAIE_A_TRANCHER);
            assertThat(r.getCandidatsIds()).as("employés actifs seulement")
                    .containsExactly(a1.toHexString(), a2.toHexString());
        });
        assertThat(paieOrigine(g)).containsEntry("rib", "SN-RIB-G1").containsEntry("numeroIpres", "IPRES-G1");
        assertThat(brut(EMPLOYES, a1)).doesNotContainKey("modePaiement");
        assertThat(mongoTemplate.count(new Query(Criteria.where("cle").in(IPRES, CSS)), Parametre.class)).isZero();
        Document r = rapport();
        assertThat(r.get("comptages", Document.class).getInteger("champsATrancher")).isEqualTo(2);
        assertThat(r.toJson()).doesNotContain("SN-RIB").doesNotContain("IPRES-G1");

        Document grilleAvant = brut(GRILLES, g);
        paie.executer(Map.of());
        assertThat(cas()).as("pas de cas en double").hasSize(2);
        assertThat(brut(GRILLES, g)).isEqualTo(grilleAvant);

        List<RapprochementGrilleDto> ecranListe = ecran.lister(null);
        RapprochementGrilleDto rib = ecranListe.stream().filter(d -> d.champ().equals("rib")).findFirst().orElseThrow();
        assertThat(rib.grilleCode()).isEqualTo("MGCP-G1");
        assertThat(rib.valeur()).isEqualTo("SN-RIB-G1");
        assertThat(rib.actionsPermises()).containsExactly("EMPLOYE", "IGNORER");
        assertThat(rib.employes()).extracting(RapprochementGrilleDto.Employe::matricule).containsExactly("MGCP-1", "MGCP-2");
    }

    @Test
    void rib_jamais_recopie_a_plusieurs_employes_ni_a_personne() {
        ObjectId g = grille("MGCP-G3", new Document("rib", "SN-RIB-G3"));
        employe("MGCP-31", "MGCP-G3", "ACTIF", new Document());
        employe("MGCP-32", "MGCP-G3", "ACTIF", new Document());
        employe("MGCP-33", "MGCP-G3", "EN_PERIODE_ESSAI", new Document());
        ObjectId vide = grille("MGCP-G0", new Document("rib", "SN-RIB-G0"));
        grilles.executer();
        paie.executer(Map.of());

        Rapprochement cas = cas(g, "rib");
        assertThatThrownBy(() -> ecran.decider(cas.getId(), decision(Action.EMPLOYE)))
                .isInstanceOf(ReferentielTiersException.class).extracting("code").isEqualTo("PLUSIEURS_EMPLOYES");
        assertThatThrownBy(() -> ecran.decider(cas(vide, "rib").getId(), decision(Action.EMPLOYE)))
                .isInstanceOf(ReferentielTiersException.class).extracting("code").isEqualTo("AUCUN_EMPLOYE");
        assertThat(cas(g, "rib").getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);
        assertThat(mongoTemplate.getCollection(EMPLOYES).countDocuments(new Document("matricule",
                new Document("$regex", "^MGCP-3")).append("modePaiement", new Document("$exists", true)))).isZero();

        paie.executer(fichier("MGCP-G3:rib;EMPLOYE;;rh;2026-12-21"));
        assertThat(cas(g, "rib").getMotif()).as("ligne du fichier refusée").isEqualTo(GrilleChampsPaieMigration.PLUSIEURS_EMPLOYES);
        assertThat(rapport().getList("rejets", Document.class)).anySatisfy(rj ->
                assertThat(rj.getString("motif")).isEqualTo(GrilleChampsPaieMigration.PLUSIEURS_EMPLOYES));
        assertThat(paieOrigine(g)).containsEntry("rib", "SN-RIB-G3");

        ecran.decider(cas(g, "rib").getId(), decision(Action.IGNORER));
        assertThat(brut(GRILLES, g)).as("tout tranché : paieOrigine retiré").doesNotContainKey("paieOrigine");
        assertThat(cas(g, "rib").getStatut()).isEqualTo(StatutRapprochement.TRAITE);
        assertThat(cas(g, "rib").getDecision().getAction()).isEqualTo("IGNORER");
    }

    @Test
    void un_seul_employe_rib_et_banque_recopies_par_l_ecran_audit_masque() {
        ObjectId g = grille("MGCP-G4", new Document("rib", "SN-RIB-G4").append("banque", "CBAO"));
        ObjectId e = employe("MGCP-41", "MGCP-G4", "ACTIF", new Document());
        employe("MGCP-42", "MGCP-G4", "SORTI", new Document());
        grilles.executer();
        paie.executer(Map.of());
        assertThatThrownBy(() -> ecran.decider(cas(g, "rib").getId(), decision(Action.EMPLOYEUR)))
                .as("un RIB ne va pas à l'employeur").isInstanceOf(IllegalArgumentException.class);

        RapprochementGrilleDto tranche = ecran.decider(cas(g, "rib").getId(), decision(Action.EMPLOYE));
        assertThat(tranche.statut()).isEqualTo(StatutRapprochement.TRAITE);
        assertThat(tranche.decision().cibleId()).isEqualTo(e.toHexString());
        assertThat(brut(EMPLOYES, e).get("modePaiement", Document.class))
                .isEqualTo(new Document("type", "VIREMENT").append("compte", "SN-RIB-G4"));
        assertThat(paieOrigine(g)).as("la banque reste à trancher").containsOnlyKeys("banque");

        ecran.decider(cas(g, "banque").getId(), decision(Action.EMPLOYE));
        assertThat(brut(EMPLOYES, e).get("modePaiement", Document.class))
                .isEqualTo(new Document("type", "VIREMENT").append("compte", "SN-RIB-G4").append("banque", "CBAO"));
        assertThat(brut(GRILLES, g)).doesNotContainKey("paieOrigine");

        List<Document> audits = mongoTemplate.getCollection(mongoTemplate.getCollectionName(EntreeAudit.class))
                .find(new Document("objetId", new Document("$in", List.of(e.toHexString(), g.toHexString()))))
                .into(new ArrayList<>());
        assertThat(audits).extracting(a -> a.getString("objetType")).contains("DOSSIER_EMPLOYE", "GRILLE_SALARIALE");
        assertThat(audits).allSatisfy(a -> assertThat(a.toJson()).doesNotContain("SN-RIB-G4").doesNotContain("CBAO"));
    }

    @Test
    void valeur_deja_presente_sur_l_employe_jamais_remplacee() {
        ObjectId g = grille("MGCP-G5", new Document("rib", "SN-RIB-G5"));
        ObjectId mobile = employe("MGCP-51", "MGCP-G5", "ACTIF", new Document("modePaiement",
                new Document("type", "MOBILE_MONEY").append("compte", "+221770000000")));
        grilles.executer();
        paie.executer(Map.of());
        assertThatThrownBy(() -> ecran.decider(cas(g, "rib").getId(), decision(Action.EMPLOYE)))
                .isInstanceOf(ReferentielTiersException.class).extracting("code").isEqualTo("CONFLIT_CHAMP");
        assertThat(brut(EMPLOYES, mobile).get("modePaiement", Document.class).getString("compte")).isEqualTo("+221770000000");

        // 0053 déjà passée (base de dev) : le RIB de la fiche est dans modePaiement.
        ObjectId g6 = grille("MGCP-G6", new Document("rib", "SN-RIB-G6"));
        ObjectId vir = employe("MGCP-61", "MGCP-G6", "ACTIF", new Document("modePaiement",
                new Document("type", "VIREMENT").append("compte", "SN-FICHE-61")));
        // Même valeur que la grille : rien à remplacer, la décision s'applique.
        ObjectId g7 = grille("MGCP-G7", new Document("rib", "SN-RIB-G7"));
        ObjectId meme = employe("MGCP-71", "MGCP-G7", "ACTIF", new Document("rib", "SN-RIB-G7"));
        grilles.executer();
        paie.executer(fichier("MGCP-G6:rib;EMPLOYE;MGCP-61;rh;2026-12-21", "MGCP-G7:rib;EMPLOYE;;rh;2026-12-21"));

        assertThat(brut(EMPLOYES, vir).get("modePaiement", Document.class).getString("compte")).isEqualTo("SN-FICHE-61");
        assertThat(cas(g6, "rib").getMotif()).isEqualTo(GrilleChampsPaieMigration.CONFLIT_CHAMP);
        assertThat(paieOrigine(g6)).containsEntry("rib", "SN-RIB-G6");
        assertThat(brut(GRILLES, g7)).doesNotContainKey("paieOrigine");
        assertThat(brut(EMPLOYES, meme).get("modePaiement", Document.class).getString("compte")).isEqualTo("SN-RIB-G7");
    }

    @Test
    void ipres_et_css_a_l_employeur_jamais_a_l_employe() {
        ObjectId g = grille("MGCP-G8", new Document("numeroIpres", "IPRES-EMP").append("numeroCss", "CSS-EMP"));
        employe("MGCP-81", "MGCP-G8", "ACTIF", new Document());
        ObjectId autre = grille("MGCP-G9", new Document("numeroIpres", "IPRES-AUTRE").append("numeroCss", "CSS-EMP"));
        grilles.executer();
        paie.executer(Map.of());

        assertThatThrownBy(() -> ecran.decider(cas(g, "numeroIpres").getId(), decision(Action.EMPLOYE)))
                .as("un n° IPRES n'est jamais recopié à un employé").isInstanceOf(IllegalArgumentException.class);
        ecran.decider(cas(g, "numeroIpres").getId(), decision(Action.EMPLOYEUR));
        ecran.decider(cas(g, "numeroCss").getId(), decision(Action.EMPLOYEUR));
        assertThat(parametreService.texteA(IPRES, LocalDate.of(2026, 12, 1))).isEqualTo("IPRES-EMP");
        assertThat(parametreService.texteA(CSS, DEBUT)).isEqualTo("CSS-EMP");
        assertThat(brut(GRILLES, g)).doesNotContainKey("paieOrigine");
        assertThat(mongoTemplate.getCollection(EMPLOYES).find(new Document("matricule", "MGCP-81")).first())
                .doesNotContainKeys("numeroIpres", "modePaiement");

        assertThatThrownBy(() -> ecran.decider(cas(autre, "numeroIpres").getId(), decision(Action.EMPLOYEUR)))
                .as("une autre valeur est déjà décidée").isInstanceOf(ReferentielTiersException.class)
                .extracting("code").isEqualTo("CONFLIT_CHAMP");
        ecran.decider(cas(autre, "numeroCss").getId(), decision(Action.EMPLOYEUR));
        assertThat(mongoTemplate.count(new Query(Criteria.where("cle").is(CSS)), Parametre.class))
                .as("même valeur : rien de plus").isEqualTo(1);
        assertThat(paieOrigine(autre)).containsOnlyKeys("numeroIpres");
    }

    /**
     * Ordre réel des ChangeUnits au premier démarrage de la V3 : 0051, 0052 puis 0053, avec un fichier
     * de décisions déjà présent (aucun cas n'existe encore). La 0052 voit les anciens {@code rib} et
     * {@code banque} des fiches, que la 0053 n'a pas encore convertis.
     */
    @Test
    void ordre_0051_0052_0053_avec_fichier_de_decisions_au_premier_demarrage() throws Exception {
        ObjectId ga = ancienneGrille("MGCP-GA", new Document("rib", "SN-RIB-GA").append("banque", "CBAO")
                .append("numeroIpres", "IPRES-GA").append("numeroCss", "CSS-GA"));
        ObjectId ea = employe("MGCP-A1", "MGCP-GA", "ACTIF", new Document());
        ObjectId gb = ancienneGrille("MGCP-GB", new Document("rib", "SN-RIB-GB"));
        ObjectId eb = employe("MGCP-B1", "MGCP-GB", "ACTIF", new Document("rib", "SN-FICHE-B1").append("banque", "SGBS"));
        ObjectId gc = ancienneGrille("MGCP-GC", new Document("rib", "SN-RIB-GC"));
        ObjectId ec = employe("MGCP-C1", "MGCP-GC", "ACTIF", new Document("banque", "BICIS"));
        Map<String, DecisionsMigration.DecisionLibre> fichier = fichier(
                "# décisions de la Direction, 21/12",
                "idSource;action;idCible;auteur;date",
                "MGCP-GA:rib;EMPLOYE;MGCP-A1;drh;2026-12-21",
                "MGCP-GA:banque;employe;;drh;2026-12-21",
                "MGCP-GA:numeroIpres;EMPLOYEUR;;drh;2026-12-21",
                ga.toHexString() + ":numeroCss;IGNORER;;drh;2026-12-21",
                "MGCP-GB:rib;EMPLOYE;;drh;2026-12-21",
                "MGCP-GC:rib;EMPLOYE;;drh;2026-12-21",
                "MGCP-INCONNUE:rib;IGNORER;;drh;2026-12-21");

        grilles.executer();
        paie.executer(fichier);
        employes.executer();

        assertThat(brut(GRILLES, ga)).doesNotContainKey("paieOrigine");
        assertThat(brut(EMPLOYES, ea).get("modePaiement", Document.class))
                .isEqualTo(new Document("type", "VIREMENT").append("compte", "SN-RIB-GA").append("banque", "CBAO"));
        assertThat(parametreService.texteA(IPRES, DEBUT)).isEqualTo("IPRES-GA");
        assertThat(mongoTemplate.count(new Query(Criteria.where("cle").is(CSS)), Parametre.class)).as("CSS ignoré").isZero();
        assertThat(cas()).extracting(Rapprochement::getObjetId).as("seul le conflit reste à trancher")
                .containsExactly(gb.toHexString() + ":rib");
        assertThat(cas(gb, "rib").getMotif()).isEqualTo(GrilleChampsPaieMigration.CONFLIT_CHAMP);

        Document b1 = brut(EMPLOYES, eb);
        assertThat(b1).doesNotContainKeys("rib", "banque");
        assertThat(b1.get("modePaiement", Document.class))
                .as("le RIB de la fiche, converti par la 0053, n'a pas été remplacé")
                .isEqualTo(new Document("type", "VIREMENT").append("compte", "SN-FICHE-B1").append("banque", "SGBS"));
        Document c1 = brut(EMPLOYES, ec);
        assertThat(c1.get("modePaiement", Document.class)).isEqualTo(new Document("type", "VIREMENT").append("compte", "SN-RIB-GC"));
        assertThat(c1.getString("banqueOrigine")).as("banque de la fiche gardée par la 0053").isEqualTo("BICIS");
        assertThat(brut(GRILLES, gc)).doesNotContainKey("paieOrigine");

        Document r = rapport();
        assertThat(r.getList("rejets", Document.class)).extracting(d -> d.getString("motif"))
                .containsExactlyInAnyOrder("DECISION_GRILLE_INCONNUE", GrilleChampsPaieMigration.CONFLIT_CHAMP);
        assertThat(r.toJson()).doesNotContain("SN-").doesNotContain("CBAO").doesNotContain("IPRES-GA");

        List<Document> avant = List.of(brut(GRILLES, ga), brut(GRILLES, gb), brut(EMPLOYES, ea), brut(EMPLOYES, eb), brut(EMPLOYES, ec));
        grilles.executer();
        paie.executer(fichier);
        employes.executer();
        assertThat(List.of(brut(GRILLES, ga), brut(GRILLES, gb), brut(EMPLOYES, ea), brut(EMPLOYES, eb), brut(EMPLOYES, ec)))
                .as("rejeu sans effet").isEqualTo(avant);
        assertThat(mongoTemplate.count(new Query(Criteria.where("cle").is(IPRES)), Parametre.class)).isEqualTo(1);
    }

    @Test
    void base_sans_paie_origine_aucune_ecriture() {
        paie.executer(Map.of());
        assertThat(rapport()).isNull();
    }

    // --- jeux ---

    /** Grille au format d'avant 1f, champs de paie à la racine : chaque test la passe à la 0051. */
    private ObjectId grille(String code, Document champsPaie) {
        return ancienneGrille(code, champsPaie);
    }

    /** Grille au format d'avant 1f : la 0051 la versionne et met les champs de paie de côté. */
    private ObjectId ancienneGrille(String code, Document champs) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(GRILLES).insertOne(new Document("_id", id).append("code", code)
                .append("libelle", "Grille " + code).append("salaireBase", 100_000L).append("actif", true)
                .append("primes", List.of()).append("indemnites", List.of()));
        mongoTemplate.getCollection(GRILLES).updateOne(new Document("_id", id), new Document("$set", champs));
        return id;
    }

    private ObjectId employe(String matricule, String categorieCode, String statut, Document champs) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(EMPLOYES).insertOne(new Document("_id", id).append("matricule", matricule)
                .append("nom", "Essai").append("prenom", matricule).append("statut", statut)
                .append("categorieCode", categorieCode).append("version", 0L));
        if (!champs.isEmpty()) {
            mongoTemplate.getCollection(EMPLOYES).updateOne(new Document("_id", id), new Document("$set", champs));
        }
        return id;
    }

    private static Map<String, DecisionsMigration.DecisionLibre> fichier(String... lignes) throws RuntimeException {
        try {
            return DecisionsMigration.lireActions(GrilleChampsPaieMigration.ID, GrilleChampsPaieMigration.ACTIONS,
                    new BufferedReader(new StringReader(String.join("\n", lignes))));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static DecisionRapprochementGrilleRequest decision(Action action) {
        return new DecisionRapprochementGrilleRequest(action, "Décision de la DRH du 21/12", null);
    }

    private List<Rapprochement> cas() {
        return mongoTemplate.find(new Query(Criteria.where("nature").is(NatureRapprochement.GRILLE_CHAMP_PAIE)
                .and("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class);
    }

    private Rapprochement cas(ObjectId grille, String champ) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.GRILLE_CHAMP_PAIE)
                .and("objetId").is(GrilleChampsPaieMigration.objetId(grille.toHexString(), champ))), Rapprochement.class);
    }

    private Document paieOrigine(ObjectId grille) {
        return brut(GRILLES, grille).get("paieOrigine", Document.class);
    }

    private Document brut(String collection, ObjectId id) {
        return mongoTemplate.getCollection(collection).find(new Document("_id", id)).first();
    }

    private Document rapport() {
        return mongoTemplate.getCollection(RapportMigration.COLLECTION)
                .find(new Document("migrationId", GrilleChampsPaieMigration.ID)).sort(new Document("_id", -1)).first();
    }
}
