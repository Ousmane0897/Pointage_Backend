package com.example.Pointage_Cleanic.Dto.stockv2;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Magasin (lot 1 / 1e). En écriture : {@code code}, {@code libelle}, {@code type}, {@code siteId},
 * {@code remarque} ; {@code typeLibelle} et {@code siteNom} sont résolus à la lecture ; l'état actif
 * ne change que par {@code /desactiver} et {@code /reactiver}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MagasinDto {
    private String id;
    private String code;
    private String libelle;
    private String type;
    private String typeLibelle;
    private String siteId;
    private String siteNom;
    private boolean actif;
    private String motifDesactivation;
    private String remarque;
}
