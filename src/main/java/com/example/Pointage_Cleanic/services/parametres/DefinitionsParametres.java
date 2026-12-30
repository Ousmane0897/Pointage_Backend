package com.example.Pointage_Cleanic.services.parametres;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.BAREME;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.BOOLEEN;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.DECIMAL;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.DUREE;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.ENTIER;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.ENUM;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.JSON;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.TEXTE;

/**
 * Les entrées du catalogue des paramètres (lot 1 / 1c, D7), regroupées par module. Chaque
 * sous-branche y ajoute les règles chiffrées qu'elle sort du code ; la ChangeUnit qui reprend une
 * valeur existante écrit sa première version (auteur « migration »).
 *
 * <p>Valeur par défaut : celle du code ou du front avant 1c (aucun changement de comportement) ;
 * l'identité de l'entreprise a des défauts neutres (D16).
 */
public final class DefinitionsParametres {

    /** Notifications (lot 1 / 1k, D14). */
    public static final class Notifications {
        public static final String CANAUX = "notifications.canaux";

        private Notifications() {
        }
    }

    /** Clés du module Stock (seuils autrefois en dur côté serveur et dupliqués dans le front). */
    public static final class Stock {
        public static final String SEUIL_DERIVE_PCT = "stock.valorisation.seuilDerivePct";
        public static final String SEUIL_DERIVE_CRITIQUE_PCT = "stock.valorisation.seuilDeriveCritiquePct";
        public static final String MARGE_MINI_PCT = "stock.valorisation.margeMiniPct";
        public static final String ECART_COUT_ANORMAL_PCT = "stock.valorisation.ecartCoutAnormalPct";
        public static final String DORMANCE = "stock.tableauBord.dormance";
        public static final String APPRO_NB_MOIS = "stock.appro.nbMoisConsommation";
        public static final String ECART_INVENTAIRE_DEFAUT_PCT = "stock.inventaire.seuilEcartJustificationDefautPct";
        public static final String PLAFOND_ALERTE_PCT = "stock.plafonds.seuilAlertePct";
        public static final String PLAFOND_DEPASSEMENT_PCT = "stock.plafonds.seuilDepassementPct";
        public static final String SURCONSOMMATION_PCT = "stock.analyse.seuilSurconsommationPct";
        /** Méthode de valorisation par défaut des produits sans méthode propre (ex-singleton). */
        public static final String METHODE_VALORISATION = "stock.valorisation.methodeDefaut";

        private Stock() {
        }
    }

    /** Clés de la paie (ex-singleton {@code parametres_paie}) : date d'effet au 1er d'un mois. */
    public static final class Paie {
        public static final String TAUX_IPRES_GENERAL_SALARIE = "rh.paie.tauxIpresGeneralSalarie";
        public static final String TAUX_IPRES_GENERAL_EMPLOYEUR = "rh.paie.tauxIpresGeneralEmployeur";
        public static final String PLAFOND_IPRES_GENERAL = "rh.paie.plafondIpresGeneral";
        public static final String TAUX_IPRES_COMPLEMENTAIRE_SALARIE = "rh.paie.tauxIpresComplementaireSalarie";
        public static final String TAUX_IPRES_COMPLEMENTAIRE_EMPLOYEUR = "rh.paie.tauxIpresComplementaireEmployeur";
        public static final String PLAFOND_IPRES_COMPLEMENTAIRE = "rh.paie.plafondIpresComplementaire";
        public static final String TAUX_CSS_PF_EMPLOYEUR = "rh.paie.tauxCssPrestationsFamilialesEmployeur";
        public static final String PLAFOND_CSS = "rh.paie.plafondCss";
        public static final String TAUX_AT_MP_DEFAUT = "rh.paie.tauxAtMpDefaut";
        public static final String MONTANT_TRIMF_MENSUEL = "rh.paie.montantTrimfMensuel";
        public static final String JOURS_OUVRABLES_STANDARD = "rh.paie.joursOuvrablesStandardMois";
        public static final String BAREME_IR = "rh.paie.baremeIr";

        private Paie() {
        }
    }

    /**
     * Identité de l'entreprise (D16, ChangeUnit 0022) : plus aucune valeur propre à une entreprise
     * dans le code. Les valeurs de départ sont écrites par {@code migrations.ValeursEntrepriseInitiales}.
     */
    public static final class Entreprise {
        public static final String RAISON_SOCIALE = "entreprise.raisonSociale";
        public static final String NOM_APPLICATION = "entreprise.nomApplication";
        public static final String SIGNATURE_EQUIPE = "entreprise.signatureEquipe";
        public static final String PIED_DE_PAGE_MAIL = "entreprise.piedDePageMail";
        public static final String EMAIL_SUPPORT = "entreprise.emailSupport";
        public static final String SITE_WEB = "entreprise.siteWeb";
        public static final String VILLE = "entreprise.ville";
        public static final String NINEA = "entreprise.ninea";
        public static final String NUMERO_IPRES_EMPLOYEUR = "entreprise.numeroIpresEmployeur";
        public static final String NUMERO_CSS_EMPLOYEUR = "entreprise.numeroCssEmployeur";

        private Entreprise() {
        }
    }

    /** Clés RH reprises de {@code application.yml} (ChangeUnit 0019). */
    public static final class Rh {
        public static final String TOLERANCE_RETARD_MINUTES = "rh.pointage.toleranceRetardMinutes";
        public static final String IMPORT_BULK_MAX = "rh.import.bulkMaxSize";

        private Rh() {
        }
    }

    /** Clés du barème des congés (ex-singleton {@code parametres_conges}). */
    public static final class Conges {
        public static final String JOURS_ACQUIS_PAR_MOIS = "rh.conges.joursAcquisParMois";
        public static final String SUPPLEMENT_ENFANTS_ACTIF = "rh.conges.supplementEnfantsActif";
        public static final String JOURS_PAR_ENFANT = "rh.conges.joursParEnfant";
        public static final String AGE_MAX_ENFANT = "rh.conges.ageMaxEnfant";
        public static final String RESERVER_AUX_MERES = "rh.conges.reserverAuxMeres";
        public static final String PLAFOND_JOURS_ENFANTS = "rh.conges.plafondJoursEnfants";
        public static final String SUPPLEMENT_ANCIENNETE_ACTIF = "rh.conges.supplementAncienneteActif";
        public static final String PALIERS_ANCIENNETE = "rh.conges.paliersAnciennete";
        public static final String PRORATISER_SUPPLEMENTS = "rh.conges.proratiserSupplements";

        private Conges() {
        }
    }

    /** Clés de la production chimie (ex-singleton {@code production_chimie_parametres}). */
    public static final class ProductionChimie {
        public static final String TOLERANCE_TOTAL_PCT = "productionChimie.formulation.toleranceTotalPct";

        private ProductionChimie() {
        }
    }

    /** Clés de l'escalade des alertes Terrain (ex-singleton {@code terrain_parametres_escalade}). */
    public static final class Escalade {
        public static final String DELAI_RETARD = "terrain.escalade.delaiRetardMinutes";
        public static final String DELAI_ABSENCE = "terrain.escalade.delaiAbsenceMinutes";
        public static final String DELAI_NIVEAU_1 = "terrain.escalade.delaiEscaladeNiveau1Minutes";
        public static final String DELAI_NIVEAU_2 = "terrain.escalade.delaiEscaladeNiveau2Minutes";
        public static final String DESTINATAIRES = "terrain.escalade.destinataires";

        private Escalade() {
        }
    }

    /**
     * Fiche site (lot 1 / 1d, D8, CDC §6.1). Les deux règles sont écrites mais désactivées tant que
     * les référentiels client et contrat (1f) et la reprise des contrats (CDC §14) ne sont pas faits.
     */
    public static final class Site {
        public static final String CLIENT_OBLIGATOIRE = "terrain.site.clientObligatoire";
        public static final String CONTRAT_OBLIGATOIRE = "terrain.site.contratObligatoire";

        private Site() {
        }
    }

    /** Connexion, session et jetons (lot 1 / 1g, D6 et F018). */
    public static final class Securite {
        public static final String ECHECS_AVANT_BLOCAGE = "securite.connexion.echecsAvantBlocage";
        public static final String FENETRE_ECHECS_MINUTES = "securite.connexion.fenetreEchecsMinutes";
        public static final String DUREE_BLOCAGE_MINUTES = "securite.connexion.dureeBlocageMinutes";
        public static final String INACTIVITE_MINUTES = "securite.session.inactiviteMinutes";
        public static final String DUREE_ACCES_MINUTES = "securite.jeton.dureeAccesMinutes";
        public static final String DUREE_SESSION_HEURES = "securite.jeton.dureeSessionHeures";
        public static final String GRACE_RAFRAICHISSEMENT_SECONDES = "securite.jeton.graceRafraichissementSecondes";
        // Double authentification par SMS (lot 1 / 1k, D9).
        public static final String CODE_VALIDITE_MINUTES = "securite.deuxiemeFacteur.validiteMinutes";
        public static final String CODE_ESSAIS = "securite.deuxiemeFacteur.essaisParCode";
        public static final String CODE_DELAI_RENVOI_SECONDES = "securite.deuxiemeFacteur.delaiRenvoiSecondes";
        public static final String CODE_ENVOIS_PAR_COMPTE_HEURE = "securite.deuxiemeFacteur.envoisParCompteParHeure";
        public static final String CODE_ENVOIS_PAR_NUMERO_JOUR = "securite.deuxiemeFacteur.envoisParNumeroPar24h";

        private Securite() {
        }
    }

    /** Fichiers et pièces jointes (lot 1 / 1i, D12). */
    public static final class Fichiers {
        public static final String TAILLE_MAX_MO = "fichiers.tailleMaxMo";

        private Fichiers() {
        }
    }

    private DefinitionsParametres() {
    }

    public static List<DefinitionParametre> toutes() {
        List<DefinitionParametre> l = new ArrayList<>();
        entreprise(l);
        paie(l);
        conges(l);
        rhDivers(l);
        escalade(l);
        site(l);
        productionChimie(l);
        stock(l);
        securite(l);
        fichiers(l);
        notifications(l);
        return List.copyOf(l);
    }

    /**
     * Identité de l'entreprise (D16) : défauts neutres (vides, sauf le nom du produit), lus à la
     * date d'envoi d'un message. NINEA et numéros d'employeur IPRES / CSS réservés (CDC §5.7, Q15).
     */
    private static void entreprise(List<DefinitionParametre> l) {
        texte(l, Entreprise.RAISON_SOCIALE, "Raison sociale", "");
        texte(l, Entreprise.NOM_APPLICATION, "Nom de l'application (e-mails)", "PointIC");
        texte(l, Entreprise.SIGNATURE_EQUIPE, "Signature des e-mails", "");
        texte(l, Entreprise.PIED_DE_PAGE_MAIL, "Pied de page des e-mails (accroche)", "");
        texte(l, Entreprise.EMAIL_SUPPORT, "Adresse e-mail du support", "");
        texte(l, Entreprise.SITE_WEB, "Site web (https://…)", "");
        texte(l, Entreprise.VILLE, "Ville, pays", "");
        texte(l, Entreprise.NINEA, "NINEA", "");
        texte(l, Entreprise.NUMERO_IPRES_EMPLOYEUR, "Numéro d'employeur IPRES", "");
        texte(l, Entreprise.NUMERO_CSS_EMPLOYEUR, "Numéro d'employeur CSS", "");
    }

    private static void texte(List<DefinitionParametre> l, String cle, String libelle, String defaut) {
        l.add(DefinitionParametre.de(cle, "entreprise", TEXTE).libelle(libelle).defaut(defaut)
                .lueA("date d'envoi du message ou d'édition du document").construire());
    }

    /** Production chimie : tolérance du contrôle du total d'une formule (± %, défaut 0,1). */
    private static void productionChimie(List<DefinitionParametre> l) {
        l.add(DefinitionParametre.de(ProductionChimie.TOLERANCE_TOTAL_PCT, "productionChimie", DECIMAL)
                .libelle("Formulation : tolérance du contrôle du total (± %)").unite("%").bornes(0.0, 100.0)
                .defaut(0.1).lueA("date de la version courante de la formulation").construire());
    }

    /**
     * Fiche site (1d) : client obligatoire, contrat en cours obligatoire pour un site actif.
     * Lus à la date de création, de modification ou de réactivation du site.
     */
    private static void site(List<DefinitionParametre> l) {
        String lueA = "date de création, de modification ou de réactivation du site";
        l.add(DefinitionParametre.de(Site.CLIENT_OBLIGATOIRE, "terrain", BOOLEEN)
                .libelle("Site : client obligatoire").defaut(false).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Site.CONTRAT_OBLIGATOIRE, "terrain", BOOLEEN)
                // Ne pas passer à true avant le lot 5 (consigne du 17/12) : un contrat en cours ne change pas sa
                // liste de sites sans avenant, et le contrat d'un site doit le lister (SITE_HORS_CONTRAT, 1f).
                .libelle("Site : un site actif est rattaché à un contrat client en cours. Ne pas activer avant "
                        + "le lot 5 : ajouter un site à un contrat en cours demande un avenant").defaut(false)
                .lueA(lueA).construire());
    }

    /**
     * Escalade des alertes Terrain : délais en minutes (défauts 15 / 60 / 30 / 120, ceux de
     * l'ancien singleton) et destinataires par niveau. Lus à la date de détection.
     */
    private static void escalade(List<DefinitionParametre> l) {
        String detection = "date de détection de l'alerte";
        String ecran = "/admin/exploitation-v2/terrain/alertes/parametres";
        minutes(l, Escalade.DELAI_RETARD, "Alerte de retard : délai après le début du créneau sans pointage", 15L, detection);
        minutes(l, Escalade.DELAI_ABSENCE, "Alerte d'absence : délai après le début du créneau sans pointage", 60L, detection);
        minutes(l, Escalade.DELAI_NIVEAU_1, "Escalade vers le responsable opérationnel après", 30L, detection);
        minutes(l, Escalade.DELAI_NIVEAU_2, "Escalade vers la direction, après le niveau 1, au bout de", 120L, detection);
        Map<String, Object> personne = new LinkedHashMap<>();
        personne.put("superviseursIds", List.of());
        personne.put("responsablesOperationnelsIds", List.of());
        personne.put("directionGeneraleIds", List.of());
        l.add(DefinitionParametre.de(Escalade.DESTINATAIRES, "terrain", JSON)
                .libelle("Destinataires des alertes par niveau d'escalade")
                .defaut(personne).lueA(detection).saisieDansModule(ecran)
                .controle(DefinitionsParametres::controlerDestinataires).construire());
    }

    /**
     * Connexion, session et jetons (lot 1 / 1g) : blocage après 3 échecs en 15 min pour 15 min
     * (D6, CDC §14), déconnexion après 30 min d'inactivité, jeton d'accès de 15 min (F018), session
     * de 12 h au plus, période de grâce du rafraîchissement de 30 s (deux onglets, décision C3).
     * Lus à la date de la connexion ou de la requête.
     */
    /**
     * Taille maximale d'un fichier déposé (1i ; le CDC ne fixe rien, 10 Mo = limite d'avant 1i),
     * lue à la date du dépôt. Le multipart de Spring borne en plus chaque requête (application.yml).
     */
    private static void fichiers(List<DefinitionParametre> l) {
        l.add(DefinitionParametre.de(Fichiers.TAILLE_MAX_MO, "fichiers", ENTIER)
                .libelle("Taille maximale d'un fichier déposé").unite("Mo").bornes(1.0, 10.0).defaut(10L)
                .lueA("date du dépôt").construire());
    }

    /**
     * Canaux de chaque type de notification (lot 1 / 1k, D14) : type → liste parmi {@code APP},
     * {@code EMAIL}, {@code SMS}. Un type absent prend ses canaux par défaut
     * ({@code TypesNotification}) ; une liste vide coupe le type. Lue à la date de l'événement.
     */
    private static void notifications(List<DefinitionParametre> l) {
        l.add(DefinitionParametre.de(Notifications.CANAUX, "notifications", JSON)
                .libelle("Canaux de chaque type de notification")
                .defaut(new LinkedHashMap<>(com.example.Pointage_Cleanic.services.notifications.TypesNotification.CANAUX_PAR_DEFAUT))
                .lueA("date de l'événement qui produit la notification")
                .controle(DefinitionsParametres::controlerCanaux).construire());
    }

    static void controlerCanaux(Object valeur) {
        if (!(valeur instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException("Objet attendu : type de notification → liste de canaux");
        }
        java.util.Set<String> canaux = java.util.Arrays.stream(
                com.example.Pointage_Cleanic.Enum.notifications.CanalNotification.values()).map(Enum::name)
                .collect(java.util.stream.Collectors.toSet());
        m.forEach((type, liste) -> {
            if (!com.example.Pointage_Cleanic.services.notifications.TypesNotification.LIBELLES.containsKey(String.valueOf(type))) {
                throw new IllegalArgumentException("Type de notification inconnu : " + type);
            }
            if (!(liste instanceof List<?> l) || !l.stream().allMatch(x -> canaux.contains(String.valueOf(x)))) {
                throw new IllegalArgumentException(type + " : liste de canaux parmi " + canaux + " attendue");
            }
        });
    }

    private static void securite(List<DefinitionParametre> l) {
        String lueA = "date de la connexion ou du rafraîchissement";
        l.add(DefinitionParametre.de(Securite.ECHECS_AVANT_BLOCAGE, "securite", ENTIER)
                .libelle("Échecs de connexion avant blocage").bornes(1.0, 20.0).defaut(3L).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Securite.FENETRE_ECHECS_MINUTES, "securite", ENTIER)
                .libelle("Fenêtre de comptage des échecs").unite("min").bornes(1.0, 1440.0).defaut(15L).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Securite.DUREE_BLOCAGE_MINUTES, "securite", ENTIER)
                .libelle("Durée du blocage après trop d'échecs").unite("min").bornes(1.0, 1440.0).defaut(15L).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Securite.INACTIVITE_MINUTES, "securite", ENTIER)
                .libelle("Déconnexion après inactivité").unite("min").bornes(5.0, 480.0).defaut(30L).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Securite.DUREE_ACCES_MINUTES, "securite", ENTIER)
                .libelle("Durée du jeton d'accès").unite("min").bornes(1.0, 60.0).defaut(15L).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Securite.DUREE_SESSION_HEURES, "securite", ENTIER)
                .libelle("Durée maximale d'une session").unite("h").bornes(1.0, 72.0).defaut(12L).lueA(lueA).construire());
        l.add(DefinitionParametre.de(Securite.GRACE_RAFRAICHISSEMENT_SECONDES, "securite", ENTIER)
                .libelle("Période de grâce du rafraîchissement (plusieurs onglets)").unite("s").bornes(0.0, 300.0)
                .defaut(30L).lueA(lueA).construire());
        String lueCode = "date de l'envoi ou de la saisie du code";
        l.add(DefinitionParametre.de(Securite.CODE_VALIDITE_MINUTES, "securite", ENTIER)
                .libelle("Validité du code de double authentification").unite("min").bornes(1.0, 15.0)
                .defaut(5L).lueA(lueCode).construire());
        l.add(DefinitionParametre.de(Securite.CODE_ESSAIS, "securite", ENTIER)
                .libelle("Essais par code de double authentification").bornes(1.0, 5.0)
                .defaut(3L).lueA(lueCode).construire());
        l.add(DefinitionParametre.de(Securite.CODE_DELAI_RENVOI_SECONDES, "securite", ENTIER)
                .libelle("Délai minimum entre deux envois de code").unite("s").bornes(0.0, 600.0)
                .defaut(60L).lueA(lueCode).construire());
        l.add(DefinitionParametre.de(Securite.CODE_ENVOIS_PAR_COMPTE_HEURE, "securite", ENTIER)
                .libelle("Codes envoyés par compte et par heure, au plus").bornes(1.0, 50.0)
                .defaut(5L).lueA(lueCode).construire());
        l.add(DefinitionParametre.de(Securite.CODE_ENVOIS_PAR_NUMERO_JOUR, "securite", ENTIER)
                .libelle("Codes envoyés par numéro et par 24 h, au plus").bornes(1.0, 100.0)
                .defaut(10L).lueA(lueCode).construire());
    }

    private static void minutes(List<DefinitionParametre> l, String cle, String libelle, long defaut, String lueA) {
        l.add(DefinitionParametre.de(cle, "terrain", ENTIER).libelle(libelle).unite("min")
                .bornes(1.0, 10_080.0).defaut(defaut).lueA(lueA).construire());
    }

    /** Trois listes d'identifiants de comptes (éventuellement vides). */
    static void controlerDestinataires(Object valeur) {
        Map<?, ?> m = (Map<?, ?>) valeur;
        for (String niveau : List.of("superviseursIds", "responsablesOperationnelsIds", "directionGeneraleIds")) {
            Object ids = m.get(niveau);
            if (ids != null && !(ids instanceof List<?> liste && liste.stream().allMatch(String.class::isInstance))) {
                throw new IllegalArgumentException(niveau + " doit être une liste d'identifiants");
            }
        }
    }

    /**
     * Réglages RH autrefois dans {@code application.yml} : tolérance de retard du pointage centralisé
     * (retard compté seulement au-delà, défaut 15) et taille maximale d'un import en masse (1000).
     */
    private static void rhDivers(List<DefinitionParametre> l) {
        l.add(DefinitionParametre.de(Rh.TOLERANCE_RETARD_MINUTES, "rh", ENTIER)
                .libelle("Pointage : tolérance de retard (retard compté au-delà)").unite("min").bornes(0.0, 240.0)
                .defaut(15L).lueA("date du pointage").construire());
        l.add(DefinitionParametre.de(Rh.IMPORT_BULK_MAX, "rh", ENTIER)
                .libelle("Import des dossiers employés : nombre maximal de lignes par envoi").unite("lignes")
                .bornes(1.0, 100_000.0).defaut(1000L).lueA("date de l'import").construire());
    }

    /**
     * Barème des congés (droit sénégalais, CDC §5.7 « Absences ») : défauts = barème légal
     * ({@code BaremeConges.defaut()}). Un exercice lit le barème en vigueur à son 31 décembre.
     */
    private static void conges(List<DefinitionParametre> l) {
        String exercice = "fin de l'exercice (31/12, aujourd'hui pour l'exercice en cours)";
        String ecran = "/admin/rh/temps-et-presences/conges/parametres";
        l.add(DefinitionParametre.de(Conges.JOURS_ACQUIS_PAR_MOIS, "rh", ENTIER)
                .libelle("Congés : jours acquis par mois de service").unite("jours").bornes(0.0, 10.0)
                .defaut(2L).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.SUPPLEMENT_ENFANTS_ACTIF, "rh", BOOLEEN)
                .libelle("Congés : majoration pour enfants à charge").defaut(true).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.JOURS_PAR_ENFANT, "rh", ENTIER)
                .libelle("Congés : jours par enfant éligible").unite("jours").bornes(0.0, 10.0)
                .defaut(1L).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.AGE_MAX_ENFANT, "rh", ENTIER)
                .libelle("Congés : âge limite (exclu) d'un enfant éligible").unite("ans").bornes(0.0, 30.0)
                .defaut(14L).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.RESERVER_AUX_MERES, "rh", BOOLEEN)
                .libelle("Congés : majoration enfants réservée aux mères").defaut(true).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.PLAFOND_JOURS_ENFANTS, "rh", ENTIER)
                .libelle("Congés : plafond de la majoration enfants (-1 = sans plafond)").unite("jours")
                .bornes(-1.0, 60.0).defaut(-1L).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.SUPPLEMENT_ANCIENNETE_ACTIF, "rh", BOOLEEN)
                .libelle("Congés : majoration d'ancienneté").defaut(true).lueA(exercice).construire());
        l.add(DefinitionParametre.de(Conges.PALIERS_ANCIENNETE, "rh", BAREME)
                .libelle("Congés : paliers d'ancienneté (non cumulatifs)")
                .defaut(List.of(palier(10, 1), palier(15, 2), palier(20, 3), palier(25, 6)))
                .lueA(exercice).saisieDansModule(ecran)
                .controle(DefinitionsParametres::controlerPaliers).construire());
        l.add(DefinitionParametre.de(Conges.PRORATISER_SUPPLEMENTS, "rh", BOOLEEN)
                .libelle("Congés : proratiser les majorations sur les mois de service").defaut(false)
                .lueA(exercice).construire());
    }

    private static Map<String, Object> palier(int annees, int jours) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("anneesAnciennete", annees);
        p.put("joursSupplementaires", jours);
        return p;
    }

    /** Ancienneté et jours renseignés, positifs, deux paliers ne partagent pas la même ancienneté. */
    static void controlerPaliers(Object valeur) {
        java.util.Set<Long> vues = new java.util.HashSet<>();
        for (Object o : (List<?>) valeur) {
            Map<?, ?> p = (Map<?, ?>) o;
            if (!(p.get("anneesAnciennete") instanceof Number a) || !(p.get("joursSupplementaires") instanceof Number j)) {
                throw new IllegalArgumentException("chaque palier porte une ancienneté et un nombre de jours");
            }
            if (a.longValue() < 0 || j.longValue() < 0) {
                throw new IllegalArgumentException("ancienneté et jours sont positifs");
            }
            if (!vues.add(a.longValue())) {
                throw new IllegalArgumentException("deux paliers ne peuvent pas partager l'ancienneté de "
                        + a.longValue() + " ans");
            }
        }
    }

    /**
     * Paie (CDC §5.7) : défauts = ceux de la migration 0010 (taux sénégalais en vigueur). Lue à la
     * période du bulletin (le 1er du mois de paie) : un bulletin recalculé garde les taux de son mois.
     */
    private static void paie(List<DefinitionParametre> l) {
        String periode = "période du bulletin (1er du mois de paie)";
        taux(l, Paie.TAUX_IPRES_GENERAL_SALARIE, "IPRES régime général : taux salarial", 0.056, periode);
        taux(l, Paie.TAUX_IPRES_GENERAL_EMPLOYEUR, "IPRES régime général : taux employeur", 0.084, periode);
        montant(l, Paie.PLAFOND_IPRES_GENERAL, "IPRES régime général : plafond mensuel", 432_000L, periode);
        taux(l, Paie.TAUX_IPRES_COMPLEMENTAIRE_SALARIE, "IPRES régime complémentaire (cadres) : taux salarial", 0.024, periode);
        taux(l, Paie.TAUX_IPRES_COMPLEMENTAIRE_EMPLOYEUR, "IPRES régime complémentaire (cadres) : taux employeur", 0.036, periode);
        montant(l, Paie.PLAFOND_IPRES_COMPLEMENTAIRE, "IPRES régime complémentaire : plafond mensuel", 1_296_000L, periode);
        taux(l, Paie.TAUX_CSS_PF_EMPLOYEUR, "CSS prestations familiales : taux employeur", 0.07, periode);
        montant(l, Paie.PLAFOND_CSS, "CSS : plafond mensuel", 63_000L, periode);
        taux(l, Paie.TAUX_AT_MP_DEFAUT, "CSS accidents du travail : taux par défaut (la grille peut le préciser)", 0.01, periode);
        montant(l, Paie.MONTANT_TRIMF_MENSUEL, "TRIMF : montant mensuel", 900L, periode);
        l.add(DefinitionParametre.de(Paie.JOURS_OUVRABLES_STANDARD, "rh", ENTIER)
                .libelle("Jours ouvrables standard d'un mois de paie").unite("jours").bornes(1.0, 31.0)
                .defaut(22L).lueA(periode).premierDuMois().construire());
        l.add(DefinitionParametre.de(Paie.BAREME_IR, "rh", BAREME)
                .libelle("Barème de l'impôt sur le revenu (tranches annuelles)")
                .defaut(List.of(
                        tranche(0L, 630_000L, 0.0),
                        tranche(630_001L, 1_500_000L, 0.20),
                        tranche(1_500_001L, 4_000_000L, 0.30),
                        tranche(4_000_001L, 8_000_000L, 0.35),
                        tranche(8_000_001L, 13_500_000L, 0.37),
                        tranche(13_500_001L, null, 0.40)))
                .lueA(periode).premierDuMois().saisieDansModule(null)
                .controle(DefinitionsParametres::controlerBaremeIr).construire());
    }

    private static void taux(List<DefinitionParametre> l, String cle, String libelle, double defaut, String lueA) {
        l.add(DefinitionParametre.de(cle, "rh", DECIMAL).libelle(libelle).unite("taux (0 à 1)")
                .bornes(0.0, 1.0).defaut(defaut).lueA(lueA).premierDuMois().construire());
    }

    private static void montant(List<DefinitionParametre> l, String cle, String libelle, long defaut, String lueA) {
        l.add(DefinitionParametre.de(cle, "rh", ENTIER).libelle(libelle).unite("F")
                .bornes(0.0, null).defaut(defaut).lueA(lueA).premierDuMois().construire());
    }

    private static Map<String, Object> tranche(Long min, Long max, double taux) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("borneMin", min);
        t.put("borneMax", max);
        t.put("taux", taux);
        return t;
    }

    /** Tranches ordonnées, bornes cohérentes, taux entre 0 et 1, dernière tranche ouverte permise. */
    static void controlerBaremeIr(Object valeur) {
        List<?> tranches = (List<?>) valeur;
        if (tranches.isEmpty()) {
            throw new IllegalArgumentException("le barème doit avoir au moins une tranche");
        }
        long precedente = -1;
        for (int i = 0; i < tranches.size(); i++) {
            Map<?, ?> t = (Map<?, ?>) tranches.get(i);
            if (!(t.get("borneMin") instanceof Number min) || !(t.get("taux") instanceof Number taux)) {
                throw new IllegalArgumentException("tranche " + (i + 1) + " : borneMin et taux sont obligatoires");
            }
            if (taux.doubleValue() < 0 || taux.doubleValue() > 1) {
                throw new IllegalArgumentException("tranche " + (i + 1) + " : taux entre 0 et 1");
            }
            if (min.longValue() <= precedente) {
                throw new IllegalArgumentException("tranche " + (i + 1) + " : les tranches doivent se suivre");
            }
            Object max = t.get("borneMax");
            if (max == null) {
                if (i != tranches.size() - 1) {
                    throw new IllegalArgumentException("seule la dernière tranche peut être sans borne haute");
                }
                precedente = Long.MAX_VALUE;
            } else if (max instanceof Number n && n.longValue() >= min.longValue()) {
                precedente = n.longValue();
            } else {
                throw new IllegalArgumentException("tranche " + (i + 1) + " : borneMax doit suivre borneMin");
            }
        }
    }

    private static void stock(List<DefinitionParametre> l) {
        String finPeriode = "date de fin de la période analysée (aujourd'hui à défaut)";
        l.add(DefinitionParametre.de(Stock.SEUIL_DERIVE_PCT, "stock", DECIMAL)
                .libelle("Dérive des coûts : seuil d'alerte (site au-dessus de la moyenne, coût produit)")
                .unite("%").bornes(0.0, 1000.0).defaut(20.0).lueA(finPeriode).construire());
        l.add(DefinitionParametre.de(Stock.SEUIL_DERIVE_CRITIQUE_PCT, "stock", DECIMAL)
                .libelle("Dérive des coûts : seuil critique")
                .unite("%").bornes(0.0, 1000.0).defaut(40.0).lueA(finPeriode).construire());
        l.add(DefinitionParametre.de(Stock.MARGE_MINI_PCT, "stock", DECIMAL)
                .libelle("Marge minimale d'un produit vendu (en dessous : non rentable)")
                .unite("%").bornes(0.0, 100.0).defaut(15.0).lueA(finPeriode).construire());
        l.add(DefinitionParametre.de(Stock.ECART_COUT_ANORMAL_PCT, "stock", DECIMAL)
                .libelle("Écart anormal entre deux coûts successifs d'un produit")
                .unite("%").bornes(0.0, 1000.0).defaut(50.0).lueA("date du jour").construire());
        l.add(DefinitionParametre.de(Stock.DORMANCE, "stock", DUREE)
                .libelle("Stock dormant : sans mouvement depuis")
                .defaut("P6M").lueA("date de fin de la période du tableau de bord").construire());
        l.add(DefinitionParametre.de(Stock.APPRO_NB_MOIS, "stock", ENTIER)
                .libelle("Approvisionnement : mois de consommation pris en compte")
                .unite("mois").bornes(1.0, 24.0).defaut(3L).lueA("date du jour").construire());
        l.add(DefinitionParametre.de(Stock.ECART_INVENTAIRE_DEFAUT_PCT, "stock", DECIMAL)
                .libelle("Inventaire : écart à justifier, proposé à la planification")
                .unite("%").bornes(0.0, 100.0).defaut(5.0).lueA("date de planification de l'inventaire").construire());
        l.add(DefinitionParametre.de(Stock.PLAFOND_ALERTE_PCT, "stock", DECIMAL)
                .libelle("Plafonds de dotation : seuil d'alerte de consommation")
                .unite("%").bornes(0.0, 1000.0).defaut(90.0).lueA("date du jour").construire());
        l.add(DefinitionParametre.de(Stock.PLAFOND_DEPASSEMENT_PCT, "stock", DECIMAL)
                .libelle("Plafonds de dotation : seuil de dépassement")
                .unite("%").bornes(0.0, 1000.0).defaut(100.0).lueA("date du jour").construire());
        l.add(DefinitionParametre.de(Stock.SURCONSOMMATION_PCT, "stock", DECIMAL)
                .libelle("Comparatif mensuel : seuil de surconsommation proposé")
                .unite("%").bornes(0.0, 1000.0).defaut(30.0).lueA("date du jour").construire());
        // Sans version saisie, la méthode globale est « non définie » (alerte METHODE_NON_DEFINIE,
        // comme avant 1c) et FIXE s'applique : la migration 0018 n'écrit une version que si le
        // singleton portait une méthode.
        l.add(DefinitionParametre.de(Stock.METHODE_VALORISATION, "stock", ENUM)
                .libelle("Valorisation : méthode par défaut des produits sans méthode propre")
                .permises("CUMP", "DERNIER_PRIX", "FIXE").defaut("FIXE")
                .lueA("date de création du bon d'entrée").construire());
    }
}
