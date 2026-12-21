package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.repositories.parametres.ParametreRepository;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.rh.CategorieProfessionnelleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Champs de paie personnels mis de côté par la 0051 dans {@code paieOrigine} d'une grille (lot 1 /
 * 1f, correction du 17/12), ChangeUnit 0052, transactionnelle et rejouable. <b>Aucune application
 * automatique</b> : un cas {@code GRILLE_CHAMP_PAIE} par valeur non vide et par grille (objet
 * {@code <grilleId>:<champ>}, candidats = employés actifs rattachés par {@code categorieCode}).
 * Décisions, de l'écran ou du fichier {@value #ID}{@code .csv} ({@code idSource} = {@code <id ou
 * code de la grille>:<champ>}, actions ci-dessous, {@code idCible} facultatif pour {@code EMPLOYE} :
 * id ou matricule de l'employé, vérifié) :
 * <ul>
 *   <li>{@code numeroIpres}, {@code numeroCss} : {@code EMPLOYEUR} (version de
 *       {@code entreprise.numeroIpresEmployeur} / {@code numeroCssEmployeur} datée du 01/01/2000 ;
 *       {@code CONFLIT_CHAMP} si une autre valeur est déjà décidée) ou {@code IGNORER} ; jamais
 *       recopiés à un employé ;</li>
 *   <li>{@code rib}, {@code banque} : {@code EMPLOYE} si <b>exactement un</b> employé actif est
 *       rattaché ({@code PLUSIEURS_EMPLOYES} s'il y en a plusieurs, {@code AUCUN_EMPLOYE} s'il n'y en a
 *       aucun) → {@code modePaiement{VIREMENT, compte, banque}}, ou {@code IGNORER}. Une valeur déjà
 *       présente sur l'employé, dans {@code modePaiement} ou encore dans {@code rib}/{@code banque} (la
 *       0053 passe après), n'est jamais remplacée : {@code CONFLIT_CHAMP}.</li>
 * </ul>
 * Une décision refusée n'est pas appliquée : rejet au rapport et cas (re)ouvert avec ce motif. Une
 * décision appliquée retire le champ de {@code paieOrigine}, retiré quand il est vide. Le rapport ne
 * contient que des identifiants, des comptages et des motifs.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GrilleChampsPaieMigration {

    public static final String ID = "0052-grille-champs-paie";
    public static final String COLLECTION = GrilleVersionsMigration.COLLECTION;
    static final String EMPLOYES = EmployesModePaiementMigration.COLLECTION;

    public static final String CHAMP_PAIE_A_TRANCHER = "CHAMP_PAIE_A_TRANCHER";
    public static final String CONFLIT_CHAMP = "CONFLIT_CHAMP";
    public static final String PLUSIEURS_EMPLOYES = "PLUSIEURS_EMPLOYES";
    public static final String AUCUN_EMPLOYE = "AUCUN_EMPLOYE";
    public static final String DECISION_INVALIDE = "DECISION_INVALIDE";
    static final String DECISION_GRILLE_INCONNUE = "DECISION_GRILLE_INCONNUE";

    public static final String EMPLOYEUR = "EMPLOYEUR";
    public static final String EMPLOYE = "EMPLOYE";
    public static final String IGNORER = "IGNORER";
    public static final Set<String> ACTIONS = Set.of(EMPLOYEUR, EMPLOYE, IGNORER);

    public static final Map<String, String> CHAMPS_EMPLOYEUR = Map.of(
            "numeroIpres", DefinitionsParametres.Entreprise.NUMERO_IPRES_EMPLOYEUR,
            "numeroCss", DefinitionsParametres.Entreprise.NUMERO_CSS_EMPLOYEUR);
    /** Champ de la grille → champ de {@code modePaiement}. */
    public static final Map<String, String> CHAMPS_EMPLOYE = Map.of("rib", "compte", "banque", "banque");

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final EcrivainParametresMigration ecrivain;
    private final ParametreRepository parametres;
    private final Clock clock;

    /** Une décision à appliquer, venue du fichier ou de l'écran. */
    private record Choix(String action, String idCible, boolean fichier) {
    }

    public static String objetId(String grilleId, String champ) {
        return grilleId + ":" + champ;
    }

    public void executer() {
        executer(decisions.chargerActions(ID, ACTIONS));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.DecisionLibre> fichier) {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        controlerFichier(fichier, c);
        for (Document g : mongoTemplate.getCollection(COLLECTION)
                .find(new Document("paieOrigine", new Document("$exists", true))).into(new ArrayList<>())) {
            traiterGrille(g, fichier, c);
        }
        if (c.comptages().isEmpty() && c.rejets().isEmpty()) {
            return; // rien à trancher : base déjà migrée, aucune écriture (MigrationsIT)
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; refus {}", ID, c.comptages(), c.parMotif());
    }

    /** Application d'une décision prise à l'écran : la migration rejouée la relit. */
    public void rejouer() {
        executer();
    }

    /** Lignes du fichier qui ne désignent aucune grille ou aucun champ de paie. */
    private void controlerFichier(Map<String, DecisionsMigration.DecisionLibre> fichier, RapportMigration.Contenu c) {
        for (DecisionsMigration.DecisionLibre d : fichier.values()) {
            int i = d.idSource().lastIndexOf(':');
            String champ = i < 0 ? "" : d.idSource().substring(i + 1);
            if (!CHAMPS_EMPLOYEUR.containsKey(champ) && !CHAMPS_EMPLOYE.containsKey(champ)) {
                c.rejeter(new RapportMigration.Rejet(COLLECTION, d.idSource(), DECISION_INVALIDE, List.of()));
            } else if (grille(d.idSource().substring(0, i)) == null) {
                c.rejeter(new RapportMigration.Rejet(COLLECTION, d.idSource(), DECISION_GRILLE_INCONNUE, List.of()));
            }
        }
    }

    private void traiterGrille(Document g, Map<String, DecisionsMigration.DecisionLibre> fichier,
                               RapportMigration.Contenu c) {
        String grilleId = idTexte(g.get("_id"));
        String code = g.getString("code");
        Document paie = g.get("paieOrigine") instanceof Document d ? d : new Document();
        List<Document> employes = employesActifs(code);
        List<String> candidats = employes.stream().map(e -> idTexte(e.get("_id"))).toList();
        Document restant = new Document(paie);
        for (String champ : GrilleVersionsMigration.CHAMPS_PAIE) {
            if (!(paie.get(champ) instanceof String valeur) || valeur.isBlank()) {
                restant.remove(champ);
                continue;
            }
            String objet = objetId(grilleId, champ);
            Choix choix = choix(fichier, grilleId, code, champ, objet);
            if (choix == null) {
                attente.signaler(NatureRapprochement.GRILLE_CHAMP_PAIE, ID, COLLECTION, objet, CHAMP_PAIE_A_TRANCHER, candidats);
                c.compter("champsATrancher");
                continue;
            }
            String refus = refus(champ, valeur, choix, employes);
            if (refus != null) {
                c.rejeter(new RapportMigration.Rejet(COLLECTION, objet, refus, candidats));
                attente.signaler(NatureRapprochement.GRILLE_CHAMP_PAIE, ID, COLLECTION, objet, refus, candidats);
                continue;
            }
            appliquer(champ, valeur, choix.action(), employes);
            restant.remove(champ);
            c.compter(RapportMigration.Contenu.cle("decides", choix.action()));
            if (choix.fichier()) {
                attente.clore(NatureRapprochement.GRILLE_CHAMP_PAIE, COLLECTION, objet, Rapprochement.Decision.builder()
                        .action(choix.action()).cibleId(choix.idCible())
                        .motif("Fichier de décisions " + ID).le(clock.instant()).build());
            }
        }
        if (restant.equals(paie)) {
            return;
        }
        Document maj = restant.isEmpty()
                ? new Document("$unset", new Document("paieOrigine", ""))
                : new Document("$set", new Document("paieOrigine", restant));
        mongoTemplate.getCollection(COLLECTION).updateOne(new Document("_id", g.get("_id")), maj);
        if (restant.isEmpty()) {
            c.compter("grillesSoldees");
        }
    }

    /** Décision du fichier (par id puis par code de la grille), sinon de l'écran, sinon {@code null}. */
    private Choix choix(Map<String, DecisionsMigration.DecisionLibre> fichier, String grilleId, String code,
                        String champ, String objet) {
        DecisionsMigration.DecisionLibre d = fichier.get(objetId(grilleId, champ));
        if (d == null && code != null) {
            d = fichier.get(objetId(code, champ));
        }
        if (d != null) {
            return new Choix(d.action(), d.idCible(), true);
        }
        Rapprochement.Decision e = attente.decision(NatureRapprochement.GRILLE_CHAMP_PAIE, COLLECTION, objet);
        return e == null ? null : new Choix(e.getAction(), e.getCibleId(), false);
    }

    /**
     * Motif du refus de la décision, ou {@code null} si elle s'applique. Seule règle de contrôle, aussi
     * appelée par l'écran avant d'enregistrer la décision.
     */
    public String refus(String champ, String valeur, String action, String idCible, List<Document> employes) {
        return refus(champ, valeur, new Choix(action, idCible, false), employes);
    }

    private String refus(String champ, String valeur, Choix choix, List<Document> employes) {
        if (IGNORER.equals(choix.action())) {
            return null;
        }
        if (CHAMPS_EMPLOYEUR.containsKey(champ)) {
            if (!EMPLOYEUR.equals(choix.action())) {
                return DECISION_INVALIDE;
            }
            List<String> decidees = parametres.findByCleOrderByDateEffetAsc(CHAMPS_EMPLOYEUR.get(champ)).stream()
                    .filter(p -> !p.isAnnulee()).map(Parametre::getValeur).filter(v -> v instanceof String s && !s.isBlank())
                    .map(v -> ((String) v).strip()).distinct().toList();
            return decidees.isEmpty() || decidees.equals(List.of(valeur.strip())) ? null : CONFLIT_CHAMP;
        }
        if (!EMPLOYE.equals(choix.action())) {
            return DECISION_INVALIDE;
        }
        if (employes.isEmpty()) {
            return AUCUN_EMPLOYE;
        }
        if (employes.size() > 1) {
            return PLUSIEURS_EMPLOYES;
        }
        Document e = employes.get(0);
        if (choix.idCible() != null && !choix.idCible().equals(idTexte(e.get("_id")))
                && !choix.idCible().equals(e.getString("matricule"))) {
            return DECISION_INVALIDE;
        }
        Document mode = e.get("modePaiement") instanceof Document m ? m : null;
        if (mode != null && mode.getString("type") != null && !"VIREMENT".equals(mode.getString("type"))) {
            return CONFLIT_CHAMP;
        }
        String present = nonVide(mode == null ? null : mode.get(CHAMPS_EMPLOYE.get(champ)));
        String ancien = nonVide(e.get(champ));
        for (String v : new String[]{present, ancien}) {
            if (v != null && !v.equals(valeur.strip())) {
                return CONFLIT_CHAMP;
            }
        }
        return null;
    }

    private void appliquer(String champ, String valeur, String action, List<Document> employes) {
        if (EMPLOYEUR.equals(action)) {
            ecrivain.ecrire(CHAMPS_EMPLOYEUR.get(champ), valeur.strip(), EcrivainParametresMigration.DEBUT_HISTORIQUE,
                    OrigineVersion.MIGRATION, "Numéro repris de la grille des salaires (" + ID + ")");
        } else if (EMPLOYE.equals(action)) {
            Document e = employes.get(0);
            Document mode = e.get("modePaiement") instanceof Document m ? new Document(m) : new Document();
            String cible = CHAMPS_EMPLOYE.get(champ);
            if (valeur.strip().equals(nonVide(mode.get(cible)))) {
                return;
            }
            if (mode.getString("type") == null) {
                mode.put("type", "VIREMENT");
            }
            mode.put(cible, valeur.strip());
            mongoTemplate.getCollection(EMPLOYES).updateOne(new Document("_id", e.get("_id")),
                    new Document("$set", new Document("modePaiement", mode)));
            employes.set(0, mongoTemplate.getCollection(EMPLOYES).find(new Document("_id", e.get("_id"))).first());
        }
    }

    /** Employés actifs rattachés à la grille par {@code categorieCode}, triés par id. */
    public List<Document> employesActifs(String code) {
        if (code == null) {
            return new ArrayList<>();
        }
        List<String> statuts = CategorieProfessionnelleService.EMPLOYES_ACTIFS.stream().map(Enum::name).toList();
        return mongoTemplate.getCollection(EMPLOYES)
                .find(new Document("categorieCode", code).append("statut", new Document("$in", statuts)))
                .sort(new Document("_id", 1)).into(new ArrayList<>());
    }

    private Document grille(String idOuCode) {
        Object id = ObjectId.isValid(idOuCode) ? new ObjectId(idOuCode) : idOuCode;
        Document g = mongoTemplate.getCollection(COLLECTION).find(new Document("_id", id)).first();
        return g != null ? g : mongoTemplate.getCollection(COLLECTION).find(new Document("code", idOuCode)).first();
    }

    private static String nonVide(Object v) {
        return v instanceof String s && !s.isBlank() ? s.strip() : null;
    }

    public static String idTexte(Object id) {
        return id instanceof ObjectId o ? o.toHexString() : Objects.toString(id);
    }
}
