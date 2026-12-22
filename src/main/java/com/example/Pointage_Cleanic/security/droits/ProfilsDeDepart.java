package com.example.Pointage_Cleanic.security.droits;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Profil;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.LECTURE;
import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.SAISIE;
import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.TOUT;
import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.VALIDATION;

/**
 * Profils de départ (lot 1 / 1g, D9, CDC §13 et matrice des droits sensibles du §13.1), écrits par
 * la ChangeUnit 0024 et modifiables ensuite dans Paramètres et accès › Profils et droits.
 *
 * <p><b>DIRECTION</b> (décision du 01/12, C1) : LECTURE sur toutes les sous-rubriques, plus le
 * niveau de chaque <b>décision métier</b> que le super-admin prend aujourd'hui (CDC §13 :
 * « validation finale », D10) : valider, refuser et annuler les bons et les inventaires (TOUT),
 * agir sur les documents de tous les auteurs ({@code stock.workflowValidation} VALIDATION),
 * supprimer un article ou une catégorie (catalogue TOUT), valider et annuler un bulletin (TOUT),
 * valider évaluations, documents et heures supplémentaires, annuler un ordre de fabrication ou une
 * affectation, clôturer un chantier (VALIDATION). L'étape Direction des congés passe par le droit
 * sensible {@code VALIDER_EN_DERNIER}. Les 5 droits sensibles, double authentification.
 *
 * <p><b>ADMIN</b> (TECHNIQUE) : TOUT sur {@code parametres.*} (CDC §13.1 : module « réservé à la
 * Direction ou à un administrateur qu'elle désigne » ; §5.7 : paramétrage d'entreprise « réservé à
 * l'administrateur »), AUCUN ailleurs, aucun droit sensible, jamais valideur.
 *
 * <p>Profils des modules pas encore livrés (Finances, Commercial) : depuis 1f, leurs fiches minimales
 * (fournisseurs ; clients et contrats clients), plus leurs droits sensibles et la double
 * authentification ; leurs autres sous-rubriques viendront avec leur lot. Les valeurs « selon
 * le choix de la Direction » ou « ses clients » de la matrice valent <b>non</b> au départ.
 */
public final class ProfilsDeDepart {

    /** Niveaux de la Direction au-delà de LECTURE : ses décisions d'aujourd'hui (C1). */
    public static final Map<String, NiveauDroit> DECISIONS_DIRECTION = decisionsDirection();

    private ProfilsDeDepart() {
    }

    private static Map<String, NiveauDroit> decisionsDirection() {
        Map<String, NiveauDroit> m = new LinkedHashMap<>();
        m.put("stock.bonsEntree", TOUT);
        m.put("stock.bonsSortie", TOUT);
        m.put("stock.inventaires", TOUT);
        m.put("stock.workflowValidation", VALIDATION);
        m.put("stock.catalogue", TOUT);
        m.put("stock.chantiers", VALIDATION);
        m.put("rh.calculBulletin", TOUT);
        m.put("rh.evaluations", VALIDATION);
        m.put("rh.documents", VALIDATION);
        m.put("rh.heuresSupplementaires", VALIDATION);
        m.put("productionChimie.ordresFabrication", VALIDATION);
        m.put("terrain.planning", VALIDATION);
        // CDC §6.4 : une alerte Terrain non prise en charge « remonte à la Direction » ; le destinataire
        // la traite ou la justifie (point d'arrêt 2 de 1g, 02/12). Ajouté aux bases existantes par la 0027.
        m.put("terrain.alertes", SAISIE);
        // Lot 1 / 1f (décision du 17/12) : la Direction valide un contrat client, comme le Responsable
        // Commercial ; le circuit de 1h dira quand elle est obligatoire. Bases existantes : 0054.
        m.put("commercial.contrats", VALIDATION);
        return Map.copyOf(m);
    }

    public static List<Profil> tous(CatalogueDroits catalogue) {
        return List.of(
                direction(catalogue),
                admin(catalogue),
                profil("RESPONSABLE_RH", "Responsable RH", "Son module en entier (RH), lecture des référentiels.",
                        module(catalogue, "rh", TOUT, referentiels(catalogue)),
                        EnumSet.of(DroitSensible.SALAIRES, DroitSensible.EXPORTER), false),
                profil("RESPONSABLE_STOCK", "Responsable Achats et Stock",
                        "Son module en entier (Stock), lecture des référentiels.",
                        module(catalogue, "stock", TOUT, referentiels(catalogue)),
                        EnumSet.of(DroitSensible.PRIX_ACHAT, DroitSensible.EXPORTER), false),
                profil("RESPONSABLE_EXPLOITATION", "Responsable Exploitation",
                        "Son module en entier (Terrain) ; les présences du personnel, ni la paie ni la rémunération.",
                        module(catalogue, "terrain", TOUT, droits(
                                "rh.pointageCentralise", LECTURE, "rh.absences", LECTURE, "rh.conges", LECTURE,
                                "rh.heuresSupplementaires", LECTURE, "rh.recapitulatif", LECTURE,
                                "referentiels.employes", LECTURE, "referentiels.sites", LECTURE,
                                "referentiels.articles", LECTURE, "referentiels.clients", LECTURE,
                                "referentiels.fournisseurs", LECTURE)),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("RESPONSABLE_CHIMIE", "Responsable Industrie",
                        "Son module en entier (production chimie), lecture des référentiels.",
                        module(catalogue, "productionChimie", TOUT, referentiels(catalogue)),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("RESPONSABLE_FINANCES", "Responsable Finances",
                        "Fournisseurs (1f), le reste du module Finances au lot 4 ; lecture des référentiels ; "
                                + "droits sensibles de la matrice du CDC §13.1.",
                        module(catalogue, "finances", TOUT, referentiels(catalogue)), EnumSet.of(DroitSensible.SALAIRES, DroitSensible.CA_SITES,
                                DroitSensible.PRIX_ACHAT, DroitSensible.EXPORTER), true),
                profil("RESPONSABLE_COMMERCIAL", "Responsable Commercial",
                        "Clients et contrats clients (1f), le reste du module Commercial à son lot ; lecture des référentiels.",
                        module(catalogue, "commercial", TOUT, referentiels(catalogue)),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("SUPERVISEUR_TERRAIN", "Superviseur terrain",
                        "Ses sites et ses agents : planning, pointages, régularisations, contrôles qualité.",
                        droits("terrain.planning", SAISIE, "terrain.pointage", SAISIE, "terrain.alertes", SAISIE,
                                "terrain.interventions", SAISIE, "terrain.controleQualite", SAISIE,
                                "terrain.sitesClients", LECTURE, "terrain.tableauBord", LECTURE,
                                "rh.pointageCentralise", LECTURE),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("AGENT", "Agent", "Uniquement « Mon espace » (CDC §13.2).",
                        Map.of(), EnumSet.noneOf(DroitSensible.class), false),
                profil("CHIMISTE", "Chimiste", "Industrie, formulations comprises ; stock de matières en lecture.",
                        droits("productionChimie.formulations", SAISIE, "productionChimie.ordresFabrication", SAISIE,
                                "productionChimie.lots", SAISIE, "productionChimie.controleQualite", SAISIE,
                                "productionChimie.conditionnement", SAISIE, "productionChimie.matieresPremieres", LECTURE,
                                "productionChimie.tableauBord", LECTURE),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("MAGASINIER", "Magasinier",
                        "Bons d'entrée et de sortie, inventaires ; distribution aux sites en lecture ; prix d'achat selon "
                                + "le choix de la Direction (non coché au départ).",
                        droits("stock.bonsEntree", SAISIE, "stock.bonsSortie", SAISIE, "stock.inventaires", SAISIE,
                                "stock.mouvements", SAISIE, "stock.catalogue", LECTURE, "stock.etatStock", LECTURE,
                                "stock.historiqueDestinataire", LECTURE),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("COMMERCIAL", "Commercial", "Ses prospects et clients, contrats en saisie (1f) ; devis à venir.",
                        droits("commercial.clients", SAISIE, "commercial.contrats", SAISIE,
                                "referentiels.clients", LECTURE, "referentiels.sites", LECTURE),
                        EnumSet.noneOf(DroitSensible.class), false),
                profil("CAISSIER", "Caissier", "Paiement des bons validés, caisse (module Finances, lot 4). Aucune validation.",
                        Map.of(), EnumSet.noneOf(DroitSensible.class), true),
                profil("COMPTABLE", "Comptable", "Finances en entier, sauf validation des paiements (lot 4) ; "
                                + "fournisseurs en saisie (1f).",
                        droits("finances.fournisseurs", SAISIE, "referentiels.fournisseurs", LECTURE), EnumSet.of(DroitSensible.SALAIRES, DroitSensible.CA_SITES,
                                DroitSensible.PRIX_ACHAT, DroitSensible.EXPORTER), true),
                profil("EXPERT_COMPTABLE", "Expert-comptable ou auditeur", "Lecture seule sur les Finances, avec exports.",
                        droits("finances.fournisseurs", LECTURE), EnumSet.of(DroitSensible.EXPORTER), false));
    }

    public static Profil direction(CatalogueDroits catalogue) {
        Map<String, NiveauDroit> d = new LinkedHashMap<>();
        catalogue.reglables().forEach(s -> d.put(s.cle(), LECTURE));
        d.putAll(DECISIONS_DIRECTION);
        Profil p = profil(Profil.DIRECTION, "Direction Générale",
                "Tout, en lecture ; validation finale (CDC §13) ; décisions métier du super-admin d'avant 1g.",
                d, EnumSet.of(DroitSensible.SALAIRES, DroitSensible.CA_SITES, DroitSensible.PRIX_ACHAT,
                        DroitSensible.EXPORTER, DroitSensible.VALIDER_EN_DERNIER), true);
        return p;
    }

    public static Profil admin(CatalogueDroits catalogue) {
        Map<String, NiveauDroit> d = new LinkedHashMap<>();
        catalogue.clesDuModule("parametres").forEach(c -> d.put(c, TOUT));
        Profil p = profil(Profil.ADMIN, "Administrateur",
                "Paramètres et accès : comptes, profils, circuits, seuils et listes, imports, journal des accès. "
                        + "Aucun droit métier, aucun droit sensible, jamais valideur.",
                d, EnumSet.noneOf(DroitSensible.class), false);
        p.setNature(NatureProfil.TECHNIQUE);
        return p;
    }

    private static Profil profil(String code, String libelle, String description, Map<String, NiveauDroit> droits,
                                 Set<DroitSensible> sensibles, boolean doubleAuthentification) {
        return Profil.builder()
                .code(code)
                .libelle(libelle)
                .description(description)
                .nature(NatureProfil.METIER)
                .droits(Profil.versListe(droits))
                .droitsSensibles(sensibles.isEmpty() ? EnumSet.noneOf(DroitSensible.class) : EnumSet.copyOf(sensibles))
                .doubleAuthentification(doubleAuthentification)
                .actif(true)
                .origine(Profil.ORIGINE_DEPART)
                .build();
    }

    private static Map<String, NiveauDroit> module(CatalogueDroits catalogue, String module, NiveauDroit niveau,
                                                   Map<String, NiveauDroit> autres) {
        Map<String, NiveauDroit> d = new LinkedHashMap<>();
        catalogue.clesDuModule(module).forEach(c -> d.put(c, niveau));
        d.putAll(autres);
        return d;
    }

    private static Map<String, NiveauDroit> referentiels(CatalogueDroits catalogue) {
        Map<String, NiveauDroit> d = new LinkedHashMap<>();
        catalogue.clesDuModule("referentiels").forEach(c -> d.put(c, LECTURE));
        return d;
    }

    private static Map<String, NiveauDroit> droits(Object... paires) {
        Map<String, NiveauDroit> d = new LinkedHashMap<>();
        for (int i = 0; i < paires.length; i += 2) {
            d.put((String) paires[i], (NiveauDroit) paires[i + 1]);
        }
        return d;
    }
}
