package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Périmètre par sites (lot 1 / 1g, D9, CDC §13.1 et §13 « Superviseur terrain : ses sites et ses
 * agents ») appliqué aux référentiels site et employé.
 *
 * <p><b>Périmètre vide = tous les sites</b> (décision du 01/12, C6) : aucun filtre. Sinon :
 * <ul>
 *   <li>sites : ceux du périmètre ({@code _id} dans la liste) ;</li>
 *   <li>employés : ceux qui ont une affectation sur un site du périmètre. Les affectations RH
 *       désignent encore le site <b>par son nom</b> ({@code siteAffecte}, rattachement par
 *       {@code siteId} en 1d) : le filtre compare les noms des sites du périmètre.</li>
 * </ul>
 * Les autres modules appliquent le périmètre à leurs pièces dans leur lot.
 */
@Component
@RequiredArgsConstructor
public class FiltrePerimetre {

    private final Droits droits;
    private final SiteClientRepository siteClientRepository;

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

    /** Filtre Mongo des dossiers employés par le nom des sites du périmètre, ou vide. */
    public Optional<Criteria> critereEmployes() {
        List<String> ids = siteIds();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        List<String> noms = siteClientRepository.findAllById(ids).stream()
                .map(SiteClient::getNom).filter(n -> n != null && !n.isBlank()).toList();
        if (noms.isEmpty()) {
            return Optional.of(Criteria.where("_id").in(List.of()));
        }
        List<Criteria> ou = noms.stream()
                .map(n -> Criteria.where("siteAffecte").regex(Pattern.quote(n), "i"))
                .toList();
        return Optional.of(new Criteria().orOperator(ou.toArray(Criteria[]::new)));
    }

    /** Site dans le périmètre. */
    public boolean siteVisible(String siteId) {
        return droits.dansPerimetre(siteId);
    }

    /** Employé visible : périmètre vide, ou un site du périmètre figure dans {@code siteAffecte}. */
    public boolean employeVisible(String siteAffecte) {
        List<String> ids = siteIds();
        if (ids.isEmpty()) {
            return true;
        }
        if (siteAffecte == null || siteAffecte.isBlank()) {
            return false;
        }
        String s = siteAffecte.toLowerCase();
        return siteClientRepository.findAllById(ids).stream()
                .map(SiteClient::getNom).filter(n -> n != null && !n.isBlank())
                .anyMatch(n -> s.contains(n.toLowerCase()));
    }
}
