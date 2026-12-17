package com.example.Pointage_Cleanic.Dto.referentiels;

import com.example.Pointage_Cleanic.Enum.commercial.StatutClient;
import com.example.Pointage_Cleanic.entities.commercial.Client;

/**
 * Client tel que le lisent les autres modules (lot 1 / 1f, D8) : de quoi le choisir dans un
 * sélecteur (site, bon de sortie, chantier) et l'afficher. La fiche complète reste sous
 * {@code /api/commercial/clients}.
 */
public record ClientReferenceDto(String id, String code, String raisonSociale, String ninea, String ville,
                                 StatutClient statut, boolean actif) {

    public static ClientReferenceDto de(Client c) {
        return new ClientReferenceDto(c.getId(), c.getCode(), c.getRaisonSociale(), c.getNinea(), c.getVille(),
                c.getStatut(), c.isActif());
    }
}
