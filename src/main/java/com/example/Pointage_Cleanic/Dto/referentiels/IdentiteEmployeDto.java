package com.example.Pointage_Cleanic.Dto.referentiels;

import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeDto;
import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.security.Sensible;
import com.example.Pointage_Cleanic.security.masquage.CoordonneesPersonne;
import com.example.Pointage_Cleanic.util.AffectationSiteUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Identité d'un employé telle que la lisent les autres modules (lot 1 / 1d, D8) : la seule
 * projection de la fiche du Personnel hors de RH. Remplace {@code DossierEmployeResumeDto}.
 *
 * <p>Aucune donnée de paie ni donnée personnelle (naissance, pièce d'identité, famille, adresse,
 * code de pointage). Téléphone et e-mail suivent la règle fixe {@code COORDONNEES}
 * ({@link com.example.Pointage_Cleanic.security.masquage.MasquageSensible}) : sinon {@code null} et
 * {@code _masques}.
 *
 * @param sites affectations en cours ou à venir : {@code siteId} et nom du site
 */
public record IdentiteEmployeDto(
        String id,
        String matricule,
        String nom,
        String prenom,
        String poste,
        String departement,
        StatutDossierEmploye statut,
        List<SiteAffecte> sites,
        String superieurId,
        @Sensible(DroitSensible.COORDONNEES) String telephone,
        @Sensible(DroitSensible.COORDONNEES) String email) implements CoordonneesPersonne {

    public record SiteAffecte(String siteId, String nom) {
    }

    public static IdentiteEmployeDto de(DossierEmploye e, LocalDate aujourdhui) {
        List<SiteAffecte> sites = AffectationSiteUtils.actives(e.getAffectations(), aujourdhui).stream()
                .map(a -> new SiteAffecte(a.getSiteId(), a.getSite())).toList();
        return new IdentiteEmployeDto(e.getId(), e.getMatricule(), e.getNom(), e.getPrenom(), e.getPoste(),
                e.getDepartement(), e.getStatut(), sites, e.getSuperieurHierarchiqueId(), e.getTelephone(), e.getEmail());
    }

    /** Depuis la vue complète du service RH (route {@code /api/gestion-personnel/employes} hors RH). */
    public static IdentiteEmployeDto de(DossierEmployeDto d, LocalDate aujourdhui) {
        List<SiteAffecte> sites = d.getAffectations() == null ? List.of() : d.getAffectations().stream()
                .filter(Objects::nonNull)
                .filter(a -> a.getDateSortie() == null || !a.getDateSortie().isBefore(aujourdhui))
                .map(a -> new SiteAffecte(a.getSiteId(), a.getSite())).toList();
        return new IdentiteEmployeDto(d.getId(), d.getMatricule(), d.getNom(), d.getPrenom(), d.getPoste(),
                d.getDepartement(), d.getStatut(), sites, d.getSuperieurHierarchiqueId(), d.getTelephone(), d.getEmail());
    }

    @Override
    public String personneId() {
        return id;
    }

    @Override
    public String superieurDeLaPersonne() {
        return superieurId;
    }

    @Override
    public List<String> sitesDeLaPersonne() {
        return sites == null ? List.of() : sites.stream().map(SiteAffecte::siteId).filter(Objects::nonNull).toList();
    }
}
