package com.example.Pointage_Cleanic.entities.commercial;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Site couvert par un contrat client (D8) : identifiant, instantané du nom écrit par le serveur, effectif prévu. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteContrat {
    private String siteId;
    /** Instantané écrit par le serveur (lu dans {@code sites_clients}). */
    private String siteNom;
    private Integer effectifPrevu;
}
