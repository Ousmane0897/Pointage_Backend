package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.util.AffectationSiteUtils;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Périmètre par sites (lot 1 / 1g, D9, CDC §13.1 et §13 « Superviseur terrain : ses sites et ses
 * agents ») appliqué aux référentiels site et employé.
 *
 * <p><b>Périmètre vide = tous les sites</b> (décision du 01/12, C6) : aucun filtre. Sinon :
 * <ul>
 *   <li>sites : ceux du périmètre ({@code _id} dans la liste) ;</li>
 *   <li>employés : ceux qui ont une affectation <b>en cours</b> sur un site du périmètre, par
 *       {@code affectations.siteId} (lot 1 / 1d, conception §3.2 ; le rattachement par nom de 1g
 *       a disparu avec la migration 0030).</li>
 * </ul>
 * Les autres modules appliquent le périmètre à leurs pièces dans leur lot.
 */
@Component
@RequiredArgsConstructor
public class FiltrePerimetre {

    private final Droits droits;
    private final Clock clock;

    /** Sites du périmètre ; vide = pas de restriction. */
    public List<String> siteIds() {
        return droits.effectifs().map(DroitsEffectifs::siteIds).orElse(List.of());
    }

    public boolean restreint() {
        return !siteIds().isEmpty();
    }

    /** Filtre Mongo des sites ({@code sites_clients}), ou vide sans restriction. */
    public Optional<Criteria> critereSites() {
        List<String> ids = siteIds();
        return ids.isEmpty() ? Optional.empty() : Optional.of(Criteria.where("_id").in(ids));
    }

    /** Filtre Mongo des dossiers employés : une affectation en cours sur un site du périmètre, ou vide. */
    public Optional<Criteria> critereEmployes() {
        List<String> ids = siteIds();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        return Optional.of(Criteria.where("affectations").elemMatch(new Criteria().andOperator(
                Criteria.where("siteId").in(ids),
                new Criteria().orOperator(Criteria.where("dateSortie").is(null),
                        Criteria.where("dateSortie").gte(aujourdhui)))));
    }

    /** Site dans le périmètre. */
    public boolean siteVisible(String siteId) {
        return droits.dansPerimetre(siteId);
    }

    /** Employé visible : périmètre vide, ou une affectation en cours sur un site du périmètre. */
    public boolean employeVisible(DossierEmploye dossier) {
        List<String> ids = siteIds();
        if (ids.isEmpty()) {
            return true;
        }
        if (dossier == null || dossier.getAffectations() == null) {
            return false;
        }
        return AffectationSiteUtils.actives(dossier.getAffectations(), LocalDate.now(clock)).stream()
                .anyMatch(a -> a.getSiteId() != null && ids.contains(a.getSiteId()));
    }
}
