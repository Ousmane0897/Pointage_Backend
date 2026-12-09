package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;

import java.util.Optional;

/**
 * Référentiel site des tests unitaires : tout libellé désigne un site d'id {@code site-<libellé
 * normalisé>} et de même nom, sauf ceux qui commencent par {@code INCONNU} (refusés). Les tests
 * d'intégration utilisent le vrai {@link ResolutionSites}.
 */
public final class ResolutionSitesDeTest extends ResolutionSites {

    private ResolutionSitesDeTest() {
        super(null);
    }

    public static ResolutionSites toutRattacher() {
        return new ResolutionSitesDeTest();
    }

    @Override
    public Optional<SiteClient> parId(String id) {
        if (id == null || id.isBlank() || id.startsWith("INCONNU")) {
            return Optional.empty();
        }
        return Optional.of(SiteClient.builder().id(id).nom(id.startsWith("site-") ? id.substring(5) : id).build());
    }

    @Override
    public Resultat resoudre(String libelle) {
        if (libelle == null || libelle.isBlank() || libelle.startsWith("INCONNU")) {
            return new Resultat(Etat.INCONNU, null, java.util.List.of());
        }
        SiteClient s = SiteClient.builder().id("site-" + Normalisation.texte(libelle).replace(' ', '-'))
                .nom(libelle.trim()).build();
        return new Resultat(Etat.RATTACHE, s, java.util.List.of(s.getId()));
    }
}
