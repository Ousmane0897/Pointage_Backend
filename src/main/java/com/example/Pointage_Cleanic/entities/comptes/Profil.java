package com.example.Pointage_Cleanic.entities.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Profil de droits (lot 1 / 1g, D9, CDC §13.1) : un niveau par sous-rubrique du catalogue
 * ({@code CatalogueDroits}), des droits sensibles cochés un par un, la double authentification.
 *
 * <p>Les droits sont rangés en liste ({@code cle}, {@code niveau}) et non en sous-document : les
 * clés contiennent un point ({@code stock.bonsEntree}), interdit dans un nom de champ MongoDB.
 *
 * <p>Un profil ne se supprime pas : il se désactive.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "profils")
public class Profil {

    public static final String DIRECTION = "DIRECTION";
    public static final String ADMIN = "ADMIN";

    public static final String ORIGINE_DEPART = "DEPART";
    public static final String ORIGINE_MIGRATION = "MIGRATION";
    public static final String ORIGINE_SAISIE = "SAISIE";

    @Id
    private String id;

    private String code;
    private String libelle;
    private String description;
    private NatureProfil nature;

    @Builder.Default
    private List<DroitSousRubrique> droits = new ArrayList<>();

    @Builder.Default
    private Set<DroitSensible> droitsSensibles = EnumSet.noneOf(DroitSensible.class);

    private boolean doubleAuthentification;
    private boolean actif;

    /** {@link #ORIGINE_DEPART} (seed CDC §13), {@link #ORIGINE_MIGRATION} (MIGRE-n), {@link #ORIGINE_SAISIE}. */
    private String origine;

    private Instant creeLe;
    private Instant modifieLe;

    @Version
    private Long version;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DroitSousRubrique {
        private String cle;
        private NiveauDroit niveau;
    }

    /** Droits en table {@code cle -> niveau} (les niveaux AUCUN sont omis). */
    public Map<String, NiveauDroit> droitsParCle() {
        Map<String, NiveauDroit> m = new LinkedHashMap<>();
        if (droits != null) {
            for (DroitSousRubrique d : droits) {
                if (d.getCle() != null && d.getNiveau() != null && d.getNiveau() != NiveauDroit.AUCUN) {
                    m.merge(d.getCle(), d.getNiveau(), NiveauDroit::max);
                }
            }
        }
        return m;
    }

    public NiveauDroit niveau(String cle) {
        return droitsParCle().getOrDefault(cle, NiveauDroit.AUCUN);
    }

    /** Liste triée par clé, sans les niveaux AUCUN. */
    public static List<DroitSousRubrique> versListe(Map<String, NiveauDroit> table) {
        List<DroitSousRubrique> l = new ArrayList<>();
        table.forEach((cle, niveau) -> {
            if (niveau != null && niveau != NiveauDroit.AUCUN) {
                l.add(new DroitSousRubrique(cle, niveau));
            }
        });
        l.sort(Comparator.comparing(DroitSousRubrique::getCle));
        return l;
    }
}
