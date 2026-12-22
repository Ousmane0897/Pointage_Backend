package com.example.Pointage_Cleanic.Dto.commercial;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.security.Sensible;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Contrat client (lot 1 / 1f). En écriture : {@code clientId}, sites ({@code siteId},
 * {@code effectifPrevu}), prestations, montant, conditions ; numéro, statut, instantanés du client
 * et des sites, dates de validation et de fin sont écrits par le serveur (ignorés en entrée).
 * Montant sous {@code CA_SITES} : masqué en lecture, 403 {@code CHAMP_SENSIBLE} s'il est envoyé sans le droit.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ContratClientDto {
    private String id;
    private Long version;
    private String numero;
    private String libelleNumero;
    private StatutContrat statut;

    private String clientId;
    private String clientCode;
    private String clientRaisonSociale;

    @Builder.Default
    private List<SiteContratDto> sites = new ArrayList<>();

    private String prestations;
    @Sensible(DroitSensible.CA_SITES)
    private Long montantMensuelHt;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateDebut;
    private Integer dureeMois;
    private boolean reconductionTacite;
    private Integer preavisJours;
    private String clauseRevision;
    private Integer delaiPaiementJours;
    private String penaliteRetard;
    private Integer volumeHeuresMensuel;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateFin;
    private String motifFin;
    private String motifAnnulation;
    private String creeParNom;
    private LocalDateTime creeLe;
    private String valideParNom;
    private LocalDateTime valideLe;
}
