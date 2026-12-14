package com.example.Pointage_Cleanic.Dto.rh;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class ValidationEvaluationRequest {

    // Le validateur est le compte connecté (1d-2) : plus de validateurId / validateurNom dans la requête.

    @Builder.Default
    private List<BesoinFormationDto> besoinsFormation = new ArrayList<>();
}