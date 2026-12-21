package com.example.Pointage_Cleanic.Dto.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.Sensible;
import com.example.Pointage_Cleanic.Enum.rh.GenreEmploye;
import com.example.Pointage_Cleanic.Enum.rh.SituationMatrimoniale;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class DossierEmployeDto {

    private String id;
    private String matricule;

    // Code agent à 4 chiffres = clé du pointage (^\d{4}$, unique)
    private String agentId;

    /** Lecture seule : date d'attribution du code, posée serveur (ignorée en écriture). */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime dateCreationAgentId;

    /** Lecture seule : vrai si la date ci-dessus est reconstituée par le backfill. */
    private Boolean dateCreationAgentIdEstimee;

    // Identité
    private String nom;
    private String prenom;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateNaissance;

    private GenreEmploye genre;
    private String nationalite;
    private String photoUrl;
    private String numeroIdentification;
    private SituationMatrimoniale situationMatrimoniale;

    // Dérivé serveur de `enfants` dès que celle-ci est renseignée ; conservé tel quel
    // sinon (dossiers antérieurs à la saisie datée).
    private Integer nombreEnfants;

    // Enfants à charge (prénom + date de naissance). Remplacés intégralement à chaque
    // écriture, comme `affectations`. Alimente le droit à congé supplémentaire par enfant.
    private List<EnfantEmployeDto> enfants;

    // Poste
    private String poste;
    private String departement;
    // Dérivé serveur (noms de affectations joints par " - "). Renvoyé en lecture ;
    // en écriture, recalculé depuis affectations si celles-ci sont présentes.
    private String siteAffecte;
    // Multi-sites : tranche horaire ("HH:mm"), période de présence et semaine ouvrée,
    // toutes propres au site et toutes optionnelles.
    private List<AffectationSiteDto> affectations;

    // Entrée dans l'ENTREPRISE (≠ AffectationSiteDto.dateEntree, l'arrivée sur un site).
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEmbauche;

    private StatutDossierEmploye statut;
    private String superieurHierarchiqueId;
    private String superieurHierarchiqueNom;
    private Integer dureeEssaiMois;

    /** Date de sortie (statut SORTI) ; aujourd'hui par défaut ; une date future programme la désactivation du compte. */
    @com.fasterxml.jackson.annotation.JsonFormat(pattern = "yyyy-MM-dd")
    private java.time.LocalDate dateSortie;

    // Rythme de travail hebdomadaire (LUN_VEN, LUN_SAM, LUN_DIM), validé côté
    // service contre l'enum JoursTravail. Nullable / optionnel.
    //
    // DÉPRÉCIÉ au profit de AffectationSiteDto.joursTravail, propre à chaque site :
    // le front ne l'envoie plus. Conservé en lecture/écriture le temps que les
    // dossiers en base soient tous migrés (la migration 0008 (AffectationSiteBackfillMigration) le recopie
    // sur chaque affectation), et parce qu'il reste le second échelon de repli des
    // consommateurs quand une affectation ne porte pas encore le sien.
    private String joursTravail;

    // Contacts
    /** Format E.164 {@code +221…} ; un numéro sénégalais à 9 chiffres est accepté et normalisé. */
    private String telephone;
    /** Valeur d'avant 1d non reprise (format inconnu ou numéro en double) : lecture seule. */
    private String telephoneOrigine;
    private String email;
    private String adresse;

    // Urgence
    private ContactUrgenceDto contactUrgence;

    // Données paie (optionnelles côté frontend, nécessaires au calcul
    // de bulletin lorsque présentes)
    private String categorieCode;
    @Sensible(DroitSensible.SALAIRES)
    private String numeroIpres;
    @Sensible(DroitSensible.SALAIRES)
    private String numeroCss;
    /** Lot 1 / 1f : remplace {@code rib} et {@code banque}. */
    @Sensible(DroitSensible.SALAIRES)
    private com.example.Pointage_Cleanic.entities.rh.ModePaiement modePaiement;
}