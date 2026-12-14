package com.example.Pointage_Cleanic.Dto.rh;

import com.example.Pointage_Cleanic.Enum.rh.NotationAlphabetique;
import com.example.Pointage_Cleanic.Enum.rh.StatutEvaluation;
import com.example.Pointage_Cleanic.Enum.rh.TypeNotation;
import com.example.Pointage_Cleanic.entities.rh.NoteEvaluation;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class EvaluationPeriodiqueDto {

    private String id;

    private String employeId;
    private String matricule;
    private String nom;
    private String prenom;
    private String departement;
    private String poste;

    private String grilleId;
    private String grilleTitre;

    private String periode;
    private TypeNotation typeNotation;

    @Builder.Default
    private List<NoteEvaluation> notesAutoEvaluation = new ArrayList<>();

    @Builder.Default
    private List<NoteEvaluation> notesManager = new ArrayList<>();

    private String commentaireEmploye;
    private String commentaireManager;
    private String objectifsPeriodeSuivante;

    private Double noteGlobale;
    private NotationAlphabetique noteAlphabetique;

    private StatutEvaluation statut;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateCreation;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateAutoEvaluation;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEvaluationManager;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateValidation;

    private String evaluateurId;
    private String evaluateurNom;

    /** Compte qui a validé l'évaluation, pris du JWT (1d-2) ; l'évaluateur n'est plus touché. */
    private String validateurCompteId;
    private String validateurNom;

    @Builder.Default
    private List<String> besoinsFormationIdentifies = new ArrayList<>();
}