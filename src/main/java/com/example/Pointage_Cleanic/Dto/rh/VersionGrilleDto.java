package com.example.Pointage_Cleanic.Dto.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.entities.rh.IndemniteCategorie;
import com.example.Pointage_Cleanic.entities.rh.PrimeCategorie;
import com.example.Pointage_Cleanic.security.Sensible;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Version datée d'une grille, en lecture (lot 1 / 1f). Rémunération sous {@code SALAIRES}. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VersionGrilleDto {

    private int numero;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEffet;
    @Sensible(DroitSensible.SALAIRES)
    private Long salaireBase;
    @Sensible(DroitSensible.SALAIRES)
    private List<PrimeCategorie> primes;
    @Sensible(DroitSensible.SALAIRES)
    private List<IndemniteCategorie> indemnites;
    private String origine;
    private String motif;
    private String saisiParNom;
    private Instant saisiLe;
    private boolean annulee;
    private String motifAnnulation;
    private String annuleeParNom;
    private Instant annuleeLe;
    /** La version est en vigueur aujourd'hui. */
    private boolean enVigueur;
}
