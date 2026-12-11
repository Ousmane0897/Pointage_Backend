package com.example.Pointage_Cleanic.Dto.rh;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class ValiderBulletinRequest {

    // Le validateur est le compte connecté (1d-2) : plus de validateurId / validateurNom dans la requête.
    private String commentaire;
}