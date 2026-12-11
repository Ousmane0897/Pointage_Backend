package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.IdentiteEmployeDto;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.security.FiltrePerimetre;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Lecture du référentiel employé par les autres modules (lot 1 / 1d, D8) : la fiche du Personnel
 * est la seule source de l'identité ; RH en est propriétaire. Recherche et projection
 * {@link IdentiteEmployeDto}, filtrées par le périmètre du compte (vide = tous). Aucune écriture.
 *
 * <p>{@link #charger(String)} sert aux services qui valident un {@code employeId} reçu et copient
 * l'identité dans leurs pièces (Terrain, Stock) : sans périmètre, c'est le serveur qui lit.
 */
@Service
@RequiredArgsConstructor
public class ReferentielEmployeLecture {

    private final MongoTemplate mongoTemplate;
    private final DossierEmployeRepository dossierEmployeRepository;
    private final FiltrePerimetre perimetre;
    private final Clock clock;

    /**
     * @param q      matricule, nom ou prénom (contient, sans casse)
     * @param statut statut de la fiche ({@code ACTIF}…), tous si absent
     * @param siteId affectation en cours sur ce site
     */
    public PageResponse<IdentiteEmployeDto> rechercher(String q, String departement, String statut, String siteId,
                                                       int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                Sort.by("nom", "prenom", "matricule")));
        if (q != null && !q.isBlank()) {
            String motif = ".*" + Pattern.quote(q.strip()) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("matricule").regex(motif, "i"),
                    Criteria.where("nom").regex(motif, "i"),
                    Criteria.where("prenom").regex(motif, "i")));
        }
        if (departement != null && !departement.isBlank()) {
            query.addCriteria(Criteria.where("departement").regex("^" + Pattern.quote(departement.strip()) + "$", "i"));
        }
        if (statut != null && !statut.isBlank()) {
            query.addCriteria(Criteria.where("statut").is(statut.strip()));
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        Criteria parSite = siteId == null || siteId.isBlank() ? null
                : Criteria.where("affectations").elemMatch(new Criteria().andOperator(
                Criteria.where("siteId").is(siteId),
                new Criteria().orOperator(Criteria.where("dateSortie").is(null), Criteria.where("dateSortie").gte(aujourdhui))));
        Optional<Criteria> filtre = perimetre.critereEmployes();
        if (parSite != null && filtre.isPresent()) {
            query.addCriteria(new Criteria().andOperator(parSite, filtre.get()));
        } else if (parSite != null) {
            query.addCriteria(parSite);
        } else {
            filtre.ifPresent(query::addCriteria);
        }
        var contenu = mongoTemplate.find(query, DossierEmploye.class).stream()
                .map(e -> IdentiteEmployeDto.de(e, aujourdhui)).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), DossierEmploye.class);
        return new PageResponse<>(contenu, total);
    }

    /** Employé visible par le compte, sinon 404 (on ne révèle pas l'existence d'une fiche hors périmètre). */
    public IdentiteEmployeDto parId(String id) {
        DossierEmploye e = dossierEmployeRepository.findById(id).filter(perimetre::employeVisible)
                .orElseThrow(() -> new ResourceNotFoundException("Employé introuvable : " + id));
        return IdentiteEmployeDto.de(e, LocalDate.now(clock));
    }

    /** Fiche lue par le serveur (validation d'un {@code employeId} reçu) ; 400 si absente. */
    public DossierEmploye charger(String employeId) {
        if (employeId == null || employeId.isBlank()) {
            throw new IllegalArgumentException("employeId obligatoire");
        }
        return dossierEmployeRepository.findById(employeId)
                .orElseThrow(() -> new IllegalArgumentException("Employé introuvable : " + employeId));
    }

    /** Fiche lue par le serveur, ou vide (dénormalisation tolérante). */
    public Optional<DossierEmploye> trouver(String employeId) {
        return employeId == null || employeId.isBlank() ? Optional.empty() : dossierEmployeRepository.findById(employeId);
    }

    /** Prénom puis nom, sans espaces superflus. */
    public static String nomComplet(DossierEmploye e) {
        String prenom = e.getPrenom() == null ? "" : e.getPrenom().trim();
        String nom = e.getNom() == null ? "" : e.getNom().trim();
        return (prenom + " " + nom).trim();
    }
}
