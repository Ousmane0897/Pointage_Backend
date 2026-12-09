package com.example.Pointage_Cleanic.Dto.referentiels;

import com.example.Pointage_Cleanic.entities.terrain.SiteClient;

/**
 * Site tel que le lisent les autres modules (lot 1 / 1d, D8) : de quoi le choisir dans un
 * sélecteur et l'afficher. La fiche complète reste sous {@code /api/terrain/sites-clients}.
 */
public record SiteReferenceDto(String id, String code, String nom, String ville, String clientId,
                               boolean actif, boolean gps) {

    public static SiteReferenceDto de(SiteClient s) {
        boolean gps = s.getCoordonnees() != null && s.getCoordonnees().getLatitude() != null
                && s.getCoordonnees().getLongitude() != null;
        return new SiteReferenceDto(s.getId(), s.getCode(), s.getNom(), s.getVille(), s.getClientId(), s.isActif(), gps);
    }
}
