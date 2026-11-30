package com.example.Pointage_Cleanic.Dto.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Une version datée d'un paramètre, telle que l'API la renvoie.
 *
 * @param statut {@code EN_VIGUEUR} (version lue aujourd'hui), {@code FUTURE}, {@code PASSEE}
 *               (remplacée), {@code ANNULEE}
 */
public record VersionParametreDto(
        String id,
        String cle,
        Object valeur,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate dateEffet,
        String saisiPar,
        String saisiParNom,
        LocalDateTime saisiLe,
        String motif,
        OrigineVersion origine,
        String statut,
        AnnulationDto annulation
) {
    public record AnnulationDto(String par, String parNom, LocalDateTime le, String motif) {
    }
}
