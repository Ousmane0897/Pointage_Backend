package com.example.Pointage_Cleanic.entities.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.rh.RegimeIpres;
import com.example.Pointage_Cleanic.security.Sensible;
import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Grille des salaires (catégorie professionnelle). Depuis le lot 1 / 1f (D8, §3.5) :
 * <ul>
 *   <li>salaire de base, primes et indemnités en <b>versions datées</b> ({@link VersionGrille}) : le
 *       bulletin lit la version en vigueur au 1er du mois de paie ;</li>
 *   <li>prêts, avances et retenues restent non datés (à revoir au lot Paie) ;</li>
 *   <li>plus de RIB, banque, n° IPRES ni n° CSS (Q15) : ceux de la personne sont sur la fiche
 *       ({@code modePaiement}, {@code numeroIpres}, {@code numeroCss}), ceux de l'employeur dans les
 *       paramètres {@code entreprise.*} ; les anciennes valeurs attendent une décision dans
 *       {@link #paieOrigine} (migration 0052) ;</li>
 *   <li>pas de suppression : désactivation motivée, refusée si la grille est encore utilisée.</li>
 * </ul>
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
@Document(collection = "categories_professionnelles")
public class CategorieProfessionnelle {

    @Id
    private String id;

    @Version
    private Long version;

    private String code;

    private String libelle;
    private String description;

    /** Masqué au journal d'audit (rémunération) : le différentiel écrit « *** ». */
    @Sensible(DroitSensible.SALAIRES)
    @Builder.Default
    private List<VersionGrille> versions = new ArrayList<>();

    @Builder.Default
    private List<PretCategorie> prets = new ArrayList<>();

    @Builder.Default
    private List<AvanceCategorie> avancesSurSalaire = new ArrayList<>();

    @Builder.Default
    private List<RetenueCategorie> retenues = new ArrayList<>();

    private RegimeIpres regimeIpres;

    private Double tauxAtMp;

    /** Anciens n° IPRES, n° CSS, RIB et banque de la grille (0051), retirés une fois tranchés (0052). */
    @Sensible(DroitSensible.SALAIRES)
    private PaieOrigine paieOrigine;

    private boolean actif;
    private String motifDesactivation;

    private Instant dateCreation;
    private Instant dateModification;

    /** Version non annulée en vigueur à cette date (la plus récente dont la date d'effet est atteinte). */
    public Optional<VersionGrille> versionA(LocalDate date) {
        return versions == null ? Optional.empty() : versions.stream()
                .filter(v -> !v.isAnnulee() && v.getDateEffet() != null && !v.getDateEffet().isAfter(date))
                .max(Comparator.comparing(VersionGrille::getDateEffet).thenComparingInt(VersionGrille::getNumero));
    }

    /** Prochaine version non annulée après cette date, s'il y en a une. */
    public Optional<VersionGrille> prochaineApres(LocalDate date) {
        return versions == null ? Optional.empty() : versions.stream()
                .filter(v -> !v.isAnnulee() && v.getDateEffet() != null && v.getDateEffet().isAfter(date))
                .min(Comparator.comparing(VersionGrille::getDateEffet));
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaieOrigine {
        private String numeroIpres;
        private String numeroCss;
        private String rib;
        private String banque;
    }
}
