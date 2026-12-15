package com.example.Pointage_Cleanic.Dto.rh;

import com.example.Pointage_Cleanic.entities.rh.CritereEvaluation;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class GrilleEvaluationDto {

    private String id;

    private String titre;
    private String description;

    @Builder.Default
    private List<String> postesConcernes = new ArrayList<>();

    @Builder.Default
    private List<String> departementsConcernes = new ArrayList<>();

    @Builder.Default
    private List<CritereEvaluation> criteres = new ArrayList<>();

    private boolean actif;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateCreation;
    /** Version lue : renvoyée telle quelle au PUT, 409 CONFLIT_VERSION si la grille a changé entre-temps. */
    private Long version;
    /** Désactivation motivée (pas de suppression, D4) : motif, auteur et date ; effacés à la réactivation. */
    private String motifDesactivation;
    private String desactiveParNom;
    private Instant desactiveLe;
}