package com.example.Pointage_Cleanic.Dto.commercial;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Site d'un contrat : en écriture {@code siteId} et {@code effectifPrevu} ; {@code siteNom} est écrit par le serveur. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteContratDto {
    private String siteId;
    private String siteNom;
    private Integer effectifPrevu;
}
