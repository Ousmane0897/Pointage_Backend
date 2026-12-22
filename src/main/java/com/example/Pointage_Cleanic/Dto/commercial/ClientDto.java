package com.example.Pointage_Cleanic.Dto.commercial;

import com.example.Pointage_Cleanic.Enum.commercial.StatutClient;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.tiers.ContactTiers;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Fiche client (lot 1 / 1f). En écriture : raison sociale, secteur, NINEA, registre de commerce,
 * adresse, ville, contacts, statut, remarque ; {@code code} est attribué par le serveur et l'état
 * actif ne change que par {@code /desactiver} et {@code /reactiver}. {@code version} : verrou optimiste
 * (facultatif en écriture).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ClientDto {
    private String id;
    private Long version;
    private String code;
    private String raisonSociale;
    private String secteur;
    private String ninea;
    private String registreCommerce;
    private String adresse;
    private String ville;
    @Builder.Default
    private List<ContactTiers> contacts = new ArrayList<>();
    private StatutClient statut;
    private boolean actif;
    private String motifDesactivation;
    private String remarque;

    public static ClientDto de(Client c) {
        return ClientDto.builder().id(c.getId()).version(c.getVersion()).code(c.getCode())
                .raisonSociale(c.getRaisonSociale()).secteur(c.getSecteur()).ninea(c.getNinea())
                .registreCommerce(c.getRegistreCommerce()).adresse(c.getAdresse()).ville(c.getVille())
                .contacts(c.getContacts() == null ? new ArrayList<>() : new ArrayList<>(c.getContacts()))
                .statut(c.getStatut()).actif(c.isActif()).motifDesactivation(c.getMotifDesactivation())
                .remarque(c.getRemarque()).build();
    }
}
