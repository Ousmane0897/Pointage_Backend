package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Rattachement d'un libellé de site à un site du référentiel (lot 1 / 1d, conception §3.2) :
 * recherche par {@code code} normalisé, puis par {@code nom} normalisé ; un seul site = rattaché,
 * aucun = {@link Etat#INCONNU}, plusieurs = {@link Etat#AMBIGU}. Partagée par la migration
 * {@code 0030} et l'écriture des affectations RH, pour que les deux appliquent la même règle.
 * Lecture seule du référentiel (le site appartient à l'Exploitation).
 */
@Component
public class ResolutionSites {

    public enum Etat { RATTACHE, INCONNU, AMBIGU }

    public record Resultat(Etat etat, SiteClient site, List<String> candidatsIds) {
        static Resultat de(List<SiteClient> candidats) {
            if (candidats.size() == 1) {
                return new Resultat(Etat.RATTACHE, candidats.get(0), List.of(candidats.get(0).getId()));
            }
            return new Resultat(candidats.isEmpty() ? Etat.INCONNU : Etat.AMBIGU, null,
                    candidats.stream().map(SiteClient::getId).toList());
        }
    }

    private final SiteClientRepository sites;

    public ResolutionSites(SiteClientRepository sites) {
        this.sites = sites;
    }

    /** Sites du référentiel parmi lesquels chercher ; surchargeable dans les tests unitaires. */
    protected List<SiteClient> sites() {
        return sites.findAll();
    }

    public Optional<SiteClient> parId(String id) {
        return id == null || id.isBlank() ? Optional.empty() : sites.findById(id);
    }

    public Resultat resoudre(String libelle) {
        return resoudre(libelle, sites());
    }

    /** Même règle, sur une liste déjà chargée (migration : une seule lecture du référentiel). */
    public static Resultat resoudre(String libelle, List<SiteClient> referentiel) {
        String cle = Normalisation.texte(libelle);
        if (cle.isEmpty()) {
            return Resultat.de(List.of());
        }
        List<SiteClient> parCode = referentiel.stream().filter(s -> cle.equals(Normalisation.texte(s.getCode()))).toList();
        if (!parCode.isEmpty()) {
            return Resultat.de(parCode);
        }
        return Resultat.de(referentiel.stream().filter(s -> cle.equals(Normalisation.texte(s.getNom()))).toList());
    }
}
