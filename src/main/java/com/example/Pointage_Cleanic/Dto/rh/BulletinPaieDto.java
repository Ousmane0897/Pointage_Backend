package com.example.Pointage_Cleanic.Dto.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.Sensible;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.entities.rh.AvanceCategorie;
import com.example.Pointage_Cleanic.entities.rh.LigneBulletin;
import com.example.Pointage_Cleanic.entities.rh.PeriodePaie;
import com.example.Pointage_Cleanic.entities.rh.PretCategorie;
import com.example.Pointage_Cleanic.entities.rh.RetenueCategorie;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class BulletinPaieDto {

    private String id;

    private String employeId;
    private String matricule;
    private String nom;
    private String prenom;
    private String poste;
    private String departement;
    private String categorieCode;
    /** Lot 1 / 1f : date d'effet de la version de la grille appliquée. */
    @com.fasterxml.jackson.annotation.JsonFormat(pattern = "yyyy-MM-dd")
    private java.time.LocalDate grilleDateEffet;
    @Sensible(DroitSensible.SALAIRES)
    private String numeroIpres;
    @Sensible(DroitSensible.SALAIRES)
    private String numeroCss;
    @Sensible(DroitSensible.SALAIRES)
    private String rib;
    @Sensible(DroitSensible.SALAIRES)
    private String banque;
    @Sensible(DroitSensible.SALAIRES)
    private String modePaiement;
    private String numeroIpresEmployeur;
    private String numeroCssEmployeur;

    private PeriodePaie periode;

    private int joursTravailles;
    private int joursAbsence;
    private int joursConge;
    private double heuresSupTotal;
    private double heuresSupMajoreesEquivalent;

    private List<LigneBulletin> lignes;

    private List<PretCategorie> pretsAppliques;
    private List<AvanceCategorie> avancesAppliquees;
    private List<RetenueCategorie> retenuesAppliquees;
    private Long totalPrets;
    private Long totalAvances;
    private Long totalRetenues;

    @Sensible(DroitSensible.SALAIRES)

    private Long salaireBrut;
    private Long totalCotisationsSalariales;
    private Long totalCotisationsPatronales;
    private Long impotRevenu;
    private Long trimf;
    @Sensible(DroitSensible.SALAIRES)
    private Long netAPayer;
    private Long coutTotalEmployeur;

    @Sensible(DroitSensible.SALAIRES)

    private Long cumulBrutAnnuel;
    private Long cumulNetAnnuel;
    private Long cumulIrAnnuel;
    private Integer soldeConges;

    private StatutBulletin statut;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateCalcul;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateValidation;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate datePaiement;

    private String validateurId;
    private String validateurNom;
    private String commentaire;
}