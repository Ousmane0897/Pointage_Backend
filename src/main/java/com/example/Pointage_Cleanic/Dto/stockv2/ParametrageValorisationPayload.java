package com.example.Pointage_Cleanic.Dto.stockv2;

import com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ParametrageValorisationPayload {
    private MethodeValorisation methodeDefaut;
    /** Date d'effet de la nouvelle version (aujourd'hui au plus tôt ; aujourd'hui si absente), lot 1 / 1c. */
    @com.fasterxml.jackson.annotation.JsonFormat(pattern = "yyyy-MM-dd")
    private java.time.LocalDate dateEffet;
    /** Motif obligatoire (10 caractères au moins). */
    private String motif;
}
