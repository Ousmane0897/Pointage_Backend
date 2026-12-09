package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import com.example.Pointage_Cleanic.services.referentiels.ResolutionSites;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Affectations RH par {@code siteId} (lot 1 / 1d, conception §3.2), ChangeUnit 0030,
 * transactionnelle et rejouable.
 *
 * <p>Pour chaque libellé distinct d'affectation sans {@code siteId} :
 * <ol>
 *   <li>décision du fichier {@code migrations/decisions/0030-sites-affectations.csv}
 *       ({@code libellé normalisé;LIER|IGNORER;siteId;auteur;date}), puis décision prise à l'écran
 *       ({@code rapprochements}) ;</li>
 *   <li>sinon règle sûre ({@link ResolutionSites}) : un seul site par code, puis par nom normalisés ;</li>
 *   <li>sinon rejet {@code SITE_INCONNU} ou {@code SITE_AMBIGU} (avec les candidats et le nombre
 *       d'affectations), cas ouvert dans {@code rapprochements} si le libellé porte au moins une
 *       affectation en cours. Les décisions se prennent <b>par libellé</b>.</li>
 * </ol>
 * Un rattachement pose {@code siteId} et garde le libellé dans {@code siteLibelleOrigine} ; le
 * libellé affiché ({@code site}) et {@code siteAffecte} ne changent pas, pour que le pointage
 * (encore par nom jusqu'au lot 2) et l'effectif par site restent identiques. Aucun nom de personne
 * au rapport : les libellés de sites n'en sont pas. Rapport écrit seulement s'il y a eu un
 * rattachement ou un rejet (une base déjà migrée ne reçoit aucune écriture).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SitesAffectationsMigration {

    public static final String ID = "0030-sites-affectations";
    /** {@code collectionObjet} des cas ouverts : un cas par libellé normalisé. */
    public static final String LIBELLES = "libelles_sites";
    static final String DOSSIERS = "dossiers_employes";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        List<SiteClient> sites = mongoTemplate.findAll(SiteClient.class);
        Map<String, SiteClient> sitesParId = new LinkedHashMap<>();
        sites.forEach(s -> sitesParId.put(s.getId(), s));
        Date aujourdhui = Date.from(LocalDate.now(clock).atStartOfDay(ZoneId.of("Africa/Dakar")).toInstant());

        RapportMigration.Contenu c = new RapportMigration.Contenu();
        Map<String, Libelle> nonRattaches = new TreeMap<>();
        Map<String, String> cibleParLibelle = new LinkedHashMap<>();

        Query avecAffectations = new Query(Criteria.where("affectations.0").exists(true));
        avecAffectations.fields().include("affectations");
        for (Document dossier : mongoTemplate.find(avecAffectations, Document.class, DOSSIERS)) {
            c.compter("dossiers");
            @SuppressWarnings("unchecked")
            List<Document> affectations = (List<Document>) dossier.get("affectations");
            boolean modifie = false;
            for (Document a : affectations) {
                if (a == null) {
                    continue;
                }
                c.compter("affectations");
                String siteId = a.getString("siteId");
                if (siteId != null && !siteId.isBlank()) {
                    c.compter(sitesParId.containsKey(siteId) ? "dejaRattachees" : "siteIdInconnu");
                    continue;
                }
                String libelle = a.getString("site");
                String cle = Normalisation.texte(libelle);
                if (cle.isEmpty()) {
                    c.compter("sansLibelle");
                    continue;
                }
                boolean enCours = a.get("dateSortie") == null || !a.getDate("dateSortie").before(aujourdhui);
                String cible = cibleParLibelle.computeIfAbsent(cle, k -> cible(k, libelle, fichier, sites, sitesParId, c));
                if (cible == null) {
                    Libelle l = nonRattaches.computeIfAbsent(cle, k -> new Libelle(ResolutionSites.resoudre(libelle, sites)));
                    l.affectations++;
                    if (enCours) {
                        l.enCours++;
                    }
                    continue;
                }
                if (cible.isEmpty()) {
                    c.compter("ignorees");
                    continue;
                }
                a.put("siteId", cible);
                a.put("siteLibelleOrigine", libelle);
                c.compter("rattachees");
                modifie = true;
            }
            if (modifie) {
                mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(dossier.get("_id"))),
                        Update.update("affectations", affectations), DOSSIERS);
                c.compter("dossiersModifies");
            }
        }

        for (Map.Entry<String, Libelle> e : nonRattaches.entrySet()) {
            Libelle l = e.getValue();
            String motif = l.resultat.etat() == ResolutionSites.Etat.AMBIGU ? "SITE_AMBIGU" : "SITE_INCONNU";
            c.rejeter(new RapportMigration.Rejet(LIBELLES, e.getKey(), motif, l.resultat.candidatsIds()));
            c.ajouter("affectationsNonRattachees", l.affectations);
            c.ajouter("affectationsEnCoursNonRattachees", l.enCours);
            if (l.enCours > 0) {
                attente.signaler(NatureRapprochement.SITE_LIBELLE, ID, LIBELLES, e.getKey(), motif, l.resultat.candidatsIds());
            } else {
                c.compter("libellesHistoriquesSeulement");
            }
        }
        if (!c.comptages().containsKey("rattachees") && c.rejets().isEmpty()) {
            return; // rien de rattaché ni de rejeté : base déjà migrée, aucune écriture
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }

    /**
     * Site retenu pour un libellé : id, {@code ""} si le libellé est ignoré par décision, {@code null}
     * s'il reste à trancher.
     */
    private String cible(String cle, String libelle, Map<String, DecisionsMigration.Decision> fichier,
                         List<SiteClient> sites, Map<String, SiteClient> sitesParId, RapportMigration.Contenu c) {
        DecisionsMigration.Decision d = fichier.get(cle);
        String action = d != null ? d.action().name() : null;
        String cibleId = d != null ? d.idCible() : null;
        String source = "decisionsFichier";
        if (d == null) {
            Rapprochement.Decision ecran = attente.decision(NatureRapprochement.SITE_LIBELLE, LIBELLES, cle);
            if (ecran != null) {
                action = ecran.getAction();
                cibleId = ecran.getCibleId();
                source = "decisionsEcran";
            }
        }
        if (Action.IGNORER.name().equals(action)) {
            c.compter("libelles." + source);
            clore(cle, Action.IGNORER.name(), null, source);
            return "";
        }
        if (Action.LIER.name().equals(action)) {
            if (cibleId != null && sitesParId.containsKey(cibleId)) {
                c.compter("libelles." + source);
                clore(cle, Action.LIER.name(), cibleId, source);
                return cibleId;
            }
            c.rejeter(new RapportMigration.Rejet(LIBELLES, cle, "DECISION_SITE_INCONNU", List.of()));
        }
        ResolutionSites.Resultat r = ResolutionSites.resoudre(libelle, sites);
        if (r.etat() == ResolutionSites.Etat.RATTACHE) {
            c.compter("libelles.regleSure");
            clore(cle, Action.LIER.name(), r.site().getId(), "regleSure");
            return r.site().getId();
        }
        return null;
    }

    private void clore(String cle, String action, String cibleId, String source) {
        attente.clore(NatureRapprochement.SITE_LIBELLE, LIBELLES, cle, Rapprochement.Decision.builder()
                .action(action).cibleId(cibleId).motif("Migration " + ID + " : " + source)
                .le(clock.instant()).build());
    }

    private static final class Libelle {
        final ResolutionSites.Resultat resultat;
        int affectations;
        int enCours;

        Libelle(ResolutionSites.Resultat resultat) {
            this.resultat = resultat;
        }
    }
}
