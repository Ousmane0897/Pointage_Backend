package com.example.Pointage_Cleanic.Dto.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.rh.RegimeIpres;
import com.example.Pointage_Cleanic.entities.rh.AvanceCategorie;
import com.example.Pointage_Cleanic.entities.rh.IndemniteCategorie;
import com.example.Pointage_Cleanic.entities.rh.PretCategorie;
import com.example.Pointage_Cleanic.entities.rh.PrimeCategorie;
import com.example.Pointage_Cleanic.entities.rh.RetenueCategorie;
import com.example.Pointage_Cleanic.security.Sensible;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Grille des salaires (lot 1 / 1f). {@code salaireBase}, {@code primes} et {@code indemnites} sont
 * ceux de la version en vigueur à la date demandée ({@code ?date=}, aujourd'hui par défaut) ;
 * ils ne changent que par une version datée ({@code POST /{id}/versions}), sauf à la création où
 * ils forment la première version ({@code dateEffet}, 1er du mois). Le {@code PUT} modifie libellé,
 * description, régime IPRES, taux AT/MP, prêts, avances et retenues ({@code version} : verrou
 * optimiste, 409 s'il a changé).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class CategorieProfessionnelleDto {

    private String id;
    private Long version;
    private String code;
    private String libelle;
    private String description;

    @Sensible(DroitSensible.SALAIRES)
    private Long salaireBase;
    @Sensible(DroitSensible.SALAIRES)
    private List<PrimeCategorie> primes;
    @Sensible(DroitSensible.SALAIRES)
    private List<IndemniteCategorie> indemnites;

    private List<PretCategorie> prets;
    private List<AvanceCategorie> avancesSurSalaire;
    private List<RetenueCategorie> retenues;

    private RegimeIpres regimeIpres;
    private Double tauxAtMp;

    /** Création : date d'effet de la première version (1er d'un mois ; par défaut le mois courant). */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEffet;

    /** Lecture seule : date d'effet de la version en vigueur à la date demandée. */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEffetEnVigueur;
    /** Lecture seule : prochaine version programmée, s'il y en a une. */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate prochaineDateEffet;
    /** Lecture seule : toutes les versions, annulées comprises. */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private List<VersionGrilleDto> versions;

    private boolean actif;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String motifDesactivation;

    private Instant dateCreation;
    private Instant dateModification;
}
