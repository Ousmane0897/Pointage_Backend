package com.example.Pointage_Cleanic.security.droits;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Catalogue des rubriques et sous-rubriques de droits (lot 1 / 1g, D9, CDC §13.1), en code.
 *
 * <p>Repris des drapeaux d'avant 1g ({@code entities/GestionModules/SousModules} : 19 RH, 27 Stock,
 * 9 Terrain, 7 Chimie, plus {@code dashboard}), complété de {@code parametres.*} (CDC §13.4),
 * {@code referentiels.*} (déclarés pour 1d) et de {@code rh.congesEquipe}.
 *
 * <ul>
 *   <li><b>lecture pure</b> : tableaux de bord, analyses et synthèses. Un drapeau migré donne
 *       LECTURE sur ces sous-rubriques, SAISIE ailleurs (migration 0025) ;</li>
 *   <li><b>calculée</b> : {@code rh.congesMesDemandes} et {@code rh.congesValidation} ne sont jamais
 *       en base (elles se déduisent du dossier employé, {@code CongeModuleEnricher}) : absentes de
 *       la matrice des profils, présentes dans {@code /api/moi/droits}.</li>
 * </ul>
 */
@Component
public class CatalogueDroits {

    public record SousRubrique(String cle, String libelle, String rubrique, String groupe,
                               boolean lecturePure, boolean calculee) {
    }

    public record Rubrique(String code, String libelle, List<SousRubrique> sousRubriques) {
    }

    private static final List<Rubrique> RUBRIQUES = construire();
    private static final Map<String, SousRubrique> PAR_CLE = indexer();

    public List<Rubrique> rubriques() {
        return RUBRIQUES;
    }

    /** Sous-rubriques réglables dans un profil (hors calculées). */
    public List<SousRubrique> reglables() {
        return RUBRIQUES.stream().flatMap(r -> r.sousRubriques().stream()).filter(s -> !s.calculee()).toList();
    }

    public List<SousRubrique> toutes() {
        return RUBRIQUES.stream().flatMap(r -> r.sousRubriques().stream()).toList();
    }

    public Optional<SousRubrique> sousRubrique(String cle) {
        return Optional.ofNullable(PAR_CLE.get(cle));
    }

    public boolean existe(String cle) {
        return PAR_CLE.containsKey(cle);
    }

    /** Clés d'une rubrique (module), hors calculées. */
    public List<String> clesDuModule(String rubrique) {
        return RUBRIQUES.stream().filter(r -> r.code().equals(rubrique))
                .flatMap(r -> r.sousRubriques().stream()).filter(s -> !s.calculee())
                .map(SousRubrique::cle).toList();
    }

    public static String rubriqueDe(String cle) {
        int i = cle.indexOf('.');
        return i < 0 ? cle : cle.substring(0, i);
    }

    private static Map<String, SousRubrique> indexer() {
        Map<String, SousRubrique> m = new LinkedHashMap<>();
        RUBRIQUES.forEach(r -> r.sousRubriques().forEach(s -> m.put(s.cle(), s)));
        return Collections.unmodifiableMap(m);
    }

    private static List<Rubrique> construire() {
        List<Rubrique> l = new ArrayList<>();

        l.add(new Rubrique("dashboard", "Tableau de bord", List.of(
                lecture("dashboard", "Tableau de bord général", "dashboard", "Tableau de bord"))));

        Constructeur rh = new Constructeur("rh");
        rh.groupe("Personnel (6.1)")
                .saisie("dossierEmploye", "Dossier employé")
                .saisie("contrats", "Contrats")
                .lecture("organigramme", "Organigramme")
                .saisie("documents", "Documents");
        rh.groupe("Temps et présences (6.2)")
                .saisie("pointageCentralise", "Pointage centralisé")
                .saisie("absences", "Absences")
                .saisie("conges", "Congés")
                .saisie("congesEquipe", "Congés de l'équipe (dépôt pour ses subordonnés)")
                .calculee("congesValidation", "Congés à valider (supérieur hiérarchique)")
                .calculee("congesMesDemandes", "Mes demandes de congé")
                .saisie("heuresSupplementaires", "Heures supplémentaires")
                .lecture("recapitulatif", "Récapitulatif mensuel");
        rh.groupe("Paie (6.3)")
                .saisie("grilleSalariale", "Grille salariale")
                .saisie("calculBulletin", "Calcul des bulletins")
                .lecture("historiquePaies", "Historique des paies")
                .saisie("declarations", "Déclarations sociales");
        rh.groupe("Développement RH (6.4)")
                .saisie("formations", "Formations")
                .saisie("evaluations", "Évaluations")
                .saisie("sanctions", "Sanctions")
                .lecture("tableauBordRh", "Tableau de bord RH");
        l.add(rh.rubrique("Ressources humaines"));

        Constructeur stock = new Constructeur("stock");
        stock.groupe("Stocks et approvisionnement (7.3)")
                .saisie("catalogue", "Catalogue des articles")
                .saisie("mouvements", "Mouvements")
                .saisie("etatStock", "État du stock")
                .saisie("inventaires", "Inventaires")
                .lecture("synthese", "Synthèse mensuelle")
                .lecture("approvisionnement", "Approvisionnement")
                .lecture("tableauBord", "Tableau de bord Stock");
        stock.groupe("Contrôle des mouvements (7.4)")
                .lecture("categorisation", "Catégorisation")
                .saisie("bonsEntree", "Bons d'entrée")
                .saisie("bonsSortie", "Bons de sortie")
                .saisie("workflowValidation", "Workflow de validation")
                .lecture("historiqueDestinataire", "Historique par destinataire")
                .saisie("plafonds", "Plafonds de dotation")
                .lecture("dotation", "Dotation prévue / réelle")
                .lecture("rapportsConso", "Rapports de consommation");
        stock.groupe("Analyse des consommations (7.5)")
                .lecture("analyseMensuelle", "Analyse mensuelle")
                .saisie("chantiers", "Chantiers")
                .lecture("dons", "Dons")
                .lecture("comparatif", "Comparatif")
                .lecture("filtresCroises", "Filtres croisés");
        stock.groupe("Valorisation financière (7.6)")
                .saisie("coutUnitaire", "Coût unitaire et prix de vente")
                .lecture("coutMouvements", "Coût des mouvements")
                .lecture("valeurStock", "Valeur du stock")
                .lecture("coutSite", "Coût par site")
                .lecture("coutChantier", "Coût par chantier")
                .lecture("marges", "Marges")
                .lecture("tableauBordFinancier", "Tableau de bord financier");
        l.add(stock.rubrique("Stock"));

        Constructeur terrain = new Constructeur("terrain");
        terrain.groupe("Exploitation terrain (5.2)")
                .saisie("sitesClients", "Sites clients")
                .saisie("planning", "Planning")
                .saisie("pointage", "Pointage")
                .saisie("alertes", "Alertes")
                .saisie("interventions", "Interventions")
                .saisie("controleQualite", "Contrôle qualité")
                .saisie("materiel", "Matériel")
                .saisie("phytosanitaire", "Phytosanitaire")
                .lecture("tableauBord", "Tableau de bord Terrain");
        l.add(terrain.rubrique("Exploitation terrain"));

        Constructeur chimie = new Constructeur("productionChimie");
        chimie.groupe("Production chimie (5.1)")
                .saisie("formulations", "Formulations")
                .saisie("ordresFabrication", "Ordres de fabrication")
                .saisie("lots", "Lots")
                .saisie("controleQualite", "Contrôle qualité")
                .saisie("matieresPremieres", "Matières premières")
                .saisie("conditionnement", "Conditionnement")
                .lecture("tableauBord", "Tableau de bord Production");
        l.add(chimie.rubrique("Industrie (production chimie)"));

        Constructeur parametres = new Constructeur("parametres");
        parametres.groupe("Paramètres et accès (CDC §13.4)")
                .saisie("utilisateurs", "Utilisateurs")
                .saisie("profils", "Profils et droits")
                .saisie("circuits", "Circuits de validation")
                .saisie("seuils", "Seuils et listes")
                .saisie("imports", "Imports et modèles")
                .lecture("journaux", "Journal des accès")
                .saisie("supervision", "Supervision technique (événements)");
        l.add(parametres.rubrique("Paramètres et accès"));

        Constructeur commercial = new Constructeur("commercial");
        commercial.groupe("Clients et contrats (CDC §9, fiches minimales du lot 1)")
                .saisie("clients", "Clients")
                .saisie("contrats", "Contrats clients");
        l.add(commercial.rubrique("Commercial"));

        Constructeur finances = new Constructeur("finances");
        finances.groupe("Fournisseurs (CDC §11.5, fiche minimale du lot 1)")
                .saisie("fournisseurs", "Fournisseurs");
        l.add(finances.rubrique("Finances"));

        Constructeur referentiels = new Constructeur("referentiels");
        referentiels.groupe("Référentiels communs (D8, 1d, 1e, 1f)")
                .saisie("employes", "Employés")
                .saisie("sites", "Sites")
                .saisie("articles", "Articles")
                .saisie("clients", "Clients")
                .saisie("fournisseurs", "Fournisseurs");
        l.add(referentiels.rubrique("Référentiels"));

        return List.copyOf(l);
    }

    private static SousRubrique lecture(String cle, String libelle, String rubrique, String groupe) {
        return new SousRubrique(cle, libelle, rubrique, groupe, true, false);
    }

    private static final class Constructeur {
        private final String rubrique;
        private final List<SousRubrique> sousRubriques = new ArrayList<>();
        private String groupe;

        Constructeur(String rubrique) {
            this.rubrique = rubrique;
        }

        Constructeur groupe(String nom) {
            this.groupe = nom;
            return this;
        }

        Constructeur saisie(String nom, String libelle) {
            sousRubriques.add(new SousRubrique(rubrique + "." + nom, libelle, rubrique, groupe, false, false));
            return this;
        }

        Constructeur lecture(String nom, String libelle) {
            sousRubriques.add(new SousRubrique(rubrique + "." + nom, libelle, rubrique, groupe, true, false));
            return this;
        }

        Constructeur calculee(String nom, String libelle) {
            sousRubriques.add(new SousRubrique(rubrique + "." + nom, libelle, rubrique, groupe, false, true));
            return this;
        }

        Rubrique rubrique(String libelle) {
            return new Rubrique(rubrique, libelle, List.copyOf(sousRubriques));
        }
    }
}
