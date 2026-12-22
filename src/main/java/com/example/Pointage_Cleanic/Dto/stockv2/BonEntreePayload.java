package com.example.Pointage_Cleanic.Dto.stockv2;

import com.example.Pointage_Cleanic.Enum.stockv2.TypeEntree;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/** Corps de création/modification d'un bon d'entrée. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class BonEntreePayload {
    private TypeEntree type;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    private String siteDestinationId;
    /** Fiche fournisseur (1f) ; obligatoire pour {@code ACHAT_FOURNISSEUR}. */
    private String fournisseurId;
    /** Ignoré depuis 1f : la raison sociale est lue dans la fiche fournisseur. */
    private String fournisseur;
    private String referenceCommande;
    private String demandeurId;
    private String commentaire;
    private List<LignePayload> lignes;
}
