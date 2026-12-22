package com.example.Pointage_Cleanic.entities.rh;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Version datée de la partie rémunération d'une grille (lot 1 / 1f, D8, §3.5) : salaire de base,
 * primes et indemnités en vigueur à partir du 1er d'un mois. Règles de {@code ParametreService} :
 * jamais passée hors migration, mois verrouillé dès qu'il a un bulletin validé, annulation d'une
 * version future seulement. Une version n'est jamais modifiée : on en programme une autre.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class VersionGrille {

    /** 1, 2, 3… dans l'ordre de saisie ; sert à désigner la version (annulation). */
    private int numero;
    private LocalDate dateEffet;

    private Long salaireBase;
    @Builder.Default
    private List<PrimeCategorie> primes = new ArrayList<>();
    @Builder.Default
    private List<IndemniteCategorie> indemnites = new ArrayList<>();

    /** {@code SAISIE} ou {@code MIGRATION}. */
    private String origine;
    private String motif;
    private String saisiParCompteId;
    private String saisiParNom;
    private Instant saisiLe;

    private boolean annulee;
    private String motifAnnulation;
    private String annuleeParNom;
    private Instant annuleeLe;
}
