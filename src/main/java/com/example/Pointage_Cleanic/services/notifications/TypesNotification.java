package com.example.Pointage_Cleanic.services.notifications;

import com.example.Pointage_Cleanic.Enum.notifications.CanalNotification;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Catalogue des types de notification (lot 1 / 1k, D14), en code. Les canaux de chaque type sont
 * un paramètre daté ({@code notifications.canaux}) ; ceux-ci en sont la valeur par défaut. Le SMS
 * n'est activé pour aucun type au départ (écart 5 : coût) ; les congés restent hors du catalogue
 * jusqu'à 1h (décision du 28/12).
 */
public final class TypesNotification {

    public static final String BON_CREE = "BON_CREE";
    public static final String BON_SOUMIS = "BON_SOUMIS";
    public static final String BON_VALIDE = "BON_VALIDE";
    public static final String BON_REFUSE = "BON_REFUSE";
    public static final String BON_REPRIS = "BON_REPRIS";
    public static final String BON_ANNULE = "BON_ANNULE";
    public static final String ALERTE_TERRAIN_OUVERTE = "ALERTE_TERRAIN_OUVERTE";
    public static final String ALERTE_TERRAIN_ESCALADEE = "ALERTE_TERRAIN_ESCALADEE";
    public static final String ALERTE_TERRAIN_RESOLUE = "ALERTE_TERRAIN_RESOLUE";

    /** Type → libellé, dans l'ordre d'affichage. */
    public static final Map<String, String> LIBELLES;
    /** Type → canaux par défaut. */
    public static final Map<String, List<String>> CANAUX_PAR_DEFAUT;

    static {
        Map<String, String> l = new LinkedHashMap<>();
        Map<String, List<String>> c = new LinkedHashMap<>();
        String app = CanalNotification.APP.name();
        // Mail de création d'un bon (7.4) : e-mail seulement, comme avant 1k.
        ajouter(l, c, BON_CREE, "Bon de stock créé", List.of(CanalNotification.EMAIL.name()));
        ajouter(l, c, BON_SOUMIS, "Bon de stock soumis à validation", List.of(app));
        ajouter(l, c, BON_VALIDE, "Bon de stock validé", List.of(app));
        ajouter(l, c, BON_REFUSE, "Bon de stock refusé", List.of(app));
        ajouter(l, c, BON_REPRIS, "Bon de stock repassé en brouillon", List.of(app));
        ajouter(l, c, BON_ANNULE, "Bon de stock annulé", List.of(app));
        ajouter(l, c, ALERTE_TERRAIN_OUVERTE, "Alerte Terrain ouverte", List.of(app));
        ajouter(l, c, ALERTE_TERRAIN_ESCALADEE, "Alerte Terrain escaladée", List.of(app));
        ajouter(l, c, ALERTE_TERRAIN_RESOLUE, "Alerte Terrain traitée ou justifiée", List.of(app));
        LIBELLES = java.util.Collections.unmodifiableMap(l);
        CANAUX_PAR_DEFAUT = java.util.Collections.unmodifiableMap(c);
    }

    private TypesNotification() {
    }

    private static void ajouter(Map<String, String> l, Map<String, List<String>> c, String type, String libelle,
                                List<String> canaux) {
        l.put(type, libelle);
        c.put(type, canaux);
    }
}
