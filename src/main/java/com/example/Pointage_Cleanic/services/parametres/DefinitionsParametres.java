package com.example.Pointage_Cleanic.services.parametres;

import java.util.ArrayList;
import java.util.List;

import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.DECIMAL;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.DUREE;
import static com.example.Pointage_Cleanic.Enum.parametres.TypeParametre.ENTIER;

/**
 * Les entrées du catalogue des paramètres (lot 1 / 1c, D7), regroupées par module. Chaque
 * sous-branche y ajoute les règles chiffrées qu'elle sort du code ; la ChangeUnit qui reprend une
 * valeur existante écrit sa première version (auteur « migration »).
 *
 * <p>Valeur par défaut : celle du code ou du front avant 1c (aucun changement de comportement) ;
 * l'identité de l'entreprise a des défauts neutres (D16).
 */
public final class DefinitionsParametres {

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

        private Stock() {
        }
    }

    private DefinitionsParametres() {
    }

    public static List<DefinitionParametre> toutes() {
        List<DefinitionParametre> l = new ArrayList<>();
        stock(l);
        return List.copyOf(l);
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
    }
}
