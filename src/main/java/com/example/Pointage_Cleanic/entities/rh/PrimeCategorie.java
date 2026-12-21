package com.example.Pointage_Cleanic.entities.rh;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class PrimeCategorie {

    private String libelle;
    private Long montant;
    private boolean imposable;
    private boolean soumiseIpres;
    private boolean soumiseCss;
}