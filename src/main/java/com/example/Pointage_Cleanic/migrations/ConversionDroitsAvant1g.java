package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import org.bson.Document;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.LECTURE;
import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.SAISIE;
import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.TOUT;
import static com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit.VALIDATION;

/**
 * Conversion des droits d'avant 1g (rôle {@code RoleAdmin} + drapeaux {@code modulesAutorises})
 * en niveaux et droits sensibles (lot 1 / 1g, D9, migration 0025). Règle : <b>chaque compte garde
 * exactement ses décisions d'accès</b> (vérifié par {@code MigrationDroitsIT} contre les décisions
 * capturées sur le code d'avant 1g).
 *
 * <ul>
 *   <li>drapeau vrai : SAISIE, ou LECTURE sur une sous-rubrique de lecture pure (tableaux de bord,
 *       analyses, synthèses) ;</li>
 *   <li>{@link #NIVEAU_DU_DRAPEAU} : sous-rubriques dont une route de décision (valider, annuler,
 *       clôturer…) était ouverte à tout porteur du drapeau, sans contrôle de rôle : le drapeau
 *       donne le niveau explicite de cette route (ou de sa remplaçante : {@code rh.grilleSalariale}
 *       donne TOUT depuis 1f, la désactivation d'une grille remplaçant son DELETE) ;</li>
 *   <li>rôle {@code RH} : TOUT sur les sous-rubriques RH (avant : tout drapeau {@code rh.*}) ;</li>
 *   <li>rôle {@code CONTROLEUR_STOCK} : clôture d'inventaire (VALIDATION), suppression d'un
 *       article ou d'une catégorie (catalogue TOUT), documents de tous les auteurs
 *       ({@code stock.workflowValidation} VALIDATION), sur les drapeaux qu'il a ;</li>
 *   <li>rôle {@code EXPLOITATION} : dépôt de congés pour ses subordonnés ({@code rh.congesEquipe}) ;</li>
 *   <li>droits sensibles : ceux qui reproduisent ce que le compte voit aujourd'hui (décision du
 *       01/12) : SALAIRES avec la paie, la grille ou le dossier employé ; PRIX_ACHAT et CA_SITES avec
 *       le Stock (prix d'achat, prix de vente et marges s'affichent dès le catalogue) ; EXPORTER pour tout
 *       compte qui a au moins un droit (toute route d'export lui était ouverte s'il en voyait
 *       l'écran) ; jamais VALIDER_EN_DERNIER.</li>
 * </ul>
 * Le drapeau {@code admin} n'ouvrait aucune route côté serveur : il est ignoré (rapport).
 */
public final class ConversionDroitsAvant1g {

    public static final Map<String, NiveauDroit> NIVEAU_DU_DRAPEAU = Map.of(
            "productionChimie.ordresFabrication", VALIDATION,
            "terrain.planning", VALIDATION,
            "stock.chantiers", VALIDATION,
            "rh.calculBulletin", TOUT,
            // 1f : DELETE de la grille remplacé par la désactivation (TOUT) ; contrepartie : le porteur
            // annule aussi une version future (VALIDATION). La revue des MIGRE-* (0028) permet de resserrer.
            "rh.grilleSalariale", TOUT,
            "rh.evaluations", VALIDATION,
            "rh.documents", VALIDATION,
            "rh.heuresSupplementaires", VALIDATION);

    static final List<String> MODULES = List.of("rh", "stock", "terrain", "productionChimie");
    static final Set<String> CALCULES = Set.of("rh.congesValidation", "rh.congesMesDemandes");
    static final Set<String> SALAIRES = Set.of("rh.grilleSalariale", "rh.calculBulletin", "rh.historiquePaies",
            "rh.declarations", "rh.dossierEmploye");

    public record Resultat(Map<String, NiveauDroit> niveaux, Set<DroitSensible> sensibles, List<String> remarques) {

        /** Signature stable : deux comptes de même signature partagent un profil MIGRE-n. */
        public String signature() {
            return niveaux + "|" + sensibles.stream().map(Enum::name).sorted().toList();
        }
    }

    private ConversionDroitsAvant1g() {
    }

    /**
     * @param role    rôle d'avant 1g ({@code RoleAdmin}, ou rôle de {@code login}), peut être nul
     * @param modules document {@code modulesAutorises}, peut être nul
     */
    public static Resultat convertir(String role, Document modules, CatalogueDroits catalogue) {
        Map<String, NiveauDroit> n = new TreeMap<>();
        List<String> remarques = new ArrayList<>();
        String r = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);

        if (modules != null) {
            if (Boolean.TRUE.equals(modules.get("dashboard"))) {
                n.put("dashboard", LECTURE);
            }
            if (Boolean.TRUE.equals(modules.get("admin"))) {
                remarques.add("drapeau admin ignoré (n'ouvrait aucune route côté serveur)");
            }
            for (String module : MODULES) {
                Object valeur = modules.get(module);
                if (Boolean.TRUE.equals(valeur)) {
                    // Ancien format booléen (rh: true = tous les drapeaux), normalement migré par 0002.
                    for (String cle : catalogue.clesDuModule(module)) {
                        if (cle.equals("rh.congesEquipe")) {
                            continue;
                        }
                        n.merge(cle, niveauDuDrapeau(cle, catalogue), NiveauDroit::max);
                    }
                } else if (valeur instanceof Document sous) {
                    for (Map.Entry<String, Object> e : sous.entrySet()) {
                        if (!Boolean.TRUE.equals(e.getValue())) {
                            continue;
                        }
                        String cle = module + "." + e.getKey();
                        if (CALCULES.contains(cle)) {
                            continue;
                        }
                        if (!catalogue.existe(cle)) {
                            remarques.add("drapeau inconnu ignoré : " + cle);
                            continue;
                        }
                        n.merge(cle, niveauDuDrapeau(cle, catalogue), NiveauDroit::max);
                    }
                }
            }
        }

        switch (r) {
            case "RH" -> catalogue.clesDuModule("rh").forEach(c -> n.put(c, TOUT));
            case "CONTROLEUR_STOCK" -> {
                n.computeIfPresent("stock.inventaires", (c, v) -> NiveauDroit.max(v, VALIDATION));
                n.computeIfPresent("stock.catalogue", (c, v) -> NiveauDroit.max(v, TOUT));
                if (!n.containsKey("stock.workflowValidation")) {
                    remarques.add("contrôleur de stock sans le drapeau workflowValidation : VALIDATION donnée "
                            + "pour garder la main sur les documents de tous les auteurs (ouvre aussi le tableau du workflow)");
                }
                n.merge("stock.workflowValidation", VALIDATION, NiveauDroit::max);
            }
            case "EXPLOITATION" -> n.merge("rh.congesEquipe", SAISIE, NiveauDroit::max);
            default -> {
                // Autres rôles : aucun effet côté serveur avant 1g.
            }
        }

        Set<DroitSensible> sensibles = EnumSet.noneOf(DroitSensible.class);
        if (n.keySet().stream().anyMatch(SALAIRES::contains)) {
            sensibles.add(DroitSensible.SALAIRES);
        }
        if (n.keySet().stream().anyMatch(c -> c.startsWith("stock."))) {
            sensibles.add(DroitSensible.PRIX_ACHAT);
        }
        if (n.keySet().stream().anyMatch(c -> c.startsWith("stock."))) {
            // Le prix de vente et les marges s'affichent dans le catalogue comme dans la valorisation.
            sensibles.add(DroitSensible.CA_SITES);
        }
        if (!n.isEmpty()) {
            sensibles.add(DroitSensible.EXPORTER);
        }
        return new Resultat(n, sensibles, remarques);
    }

    static NiveauDroit niveauDuDrapeau(String cle, CatalogueDroits catalogue) {
        NiveauDroit special = NIVEAU_DU_DRAPEAU.get(cle);
        if (special != null) {
            return special;
        }
        return catalogue.sousRubrique(cle).map(s -> s.lecturePure() ? LECTURE : SAISIE).orElse(SAISIE);
    }
}
