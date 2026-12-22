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

import java.time.LocalDate;
import java.util.List;

/**
 * Nouvelle version datée d'une grille (lot 1 / 1f) : date d'effet au 1er d'un mois, jamais passée
 * (422 {@code DATE_EFFET_PASSEE}), pas dans un mois qui a un bulletin validé ; motif ≥ 10.
 * Salaire, primes et indemnités exigent {@code SALAIRES} (403 {@code CHAMP_SENSIBLE}).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VersionGrilleRequest {

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEffet;
    @Sensible(DroitSensible.SALAIRES)
    private Long salaireBase;
    @Sensible(DroitSensible.SALAIRES)
    private List<PrimeCategorie> primes;
    @Sensible(DroitSensible.SALAIRES)
    private List<IndemniteCategorie> indemnites;
    private String motif;
}
