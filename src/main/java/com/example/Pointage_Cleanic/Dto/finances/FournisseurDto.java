package com.example.Pointage_Cleanic.Dto.finances;

import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.entities.tiers.ContactTiers;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Fiche fournisseur (lot 1 / 1f). En écriture : raison sociale, NINEA, adresse, ville, contacts,
 * condition de paiement (code de {@code entreprise.conditionsPaiement}), remarque ; {@code code} est
 * attribué par le serveur ; l'état actif ne change que par {@code /desactiver} et {@code /reactiver}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class FournisseurDto {
    private String id;
    private Long version;
    private String code;
    private String raisonSociale;
    private String ninea;
    private String adresse;
    private String ville;
    @Builder.Default
    private List<ContactTiers> contacts = new ArrayList<>();
    private String conditionPaiement;
    private String conditionPaiementLibelle;
    private boolean actif;
    private String motifDesactivation;
    private String remarque;

    public static FournisseurDto de(Fournisseur f, String conditionPaiementLibelle) {
        return FournisseurDto.builder().id(f.getId()).version(f.getVersion()).code(f.getCode())
                .raisonSociale(f.getRaisonSociale()).ninea(f.getNinea()).adresse(f.getAdresse()).ville(f.getVille())
                .contacts(f.getContacts() == null ? new ArrayList<>() : new ArrayList<>(f.getContacts()))
                .conditionPaiement(f.getConditionPaiement()).conditionPaiementLibelle(conditionPaiementLibelle)
                .actif(f.isActif()).motifDesactivation(f.getMotifDesactivation()).remarque(f.getRemarque()).build();
    }
}
