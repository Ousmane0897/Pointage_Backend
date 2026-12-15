package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rh.GrilleEvaluationDto;
import com.example.Pointage_Cleanic.Mapper.rh.GrilleEvaluationMapper;
import com.example.Pointage_Cleanic.entities.rh.CritereEvaluation;
import com.example.Pointage_Cleanic.entities.rh.GrilleEvaluation;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.TransitionInterditeException;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Grilles d'évaluation RH (correctifs e2e 1d-2) : liste paginée avec recherche, lecture, création,
 * modification sous verrou optimiste, désactivation motivée et réactivation. Pas de suppression (D4) :
 * une grille désactivée reste lisible par les évaluations qui l'utilisent, mais n'est plus proposée
 * pour une nouvelle évaluation.
 *
 * <p>Règles, les mêmes que le formulaire : titre obligatoire ; au moins un critère, chacun avec un code
 * (unique dans la grille) et un libellé ; poids de 1 à 100 ; somme des poids = 100.
 */
@Service
@RequiredArgsConstructor
public class GrilleEvaluationService {

    static final int MOTIF_MINIMUM = 10;
    private static final int TAILLE_MAX = 200;

    private final MongoTemplate mongoTemplate;
    private final GrilleEvaluationMapper mapper;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    /** Triées par titre ; {@code q} cherche dans le titre et la description ; {@code actif} facultatif. */
    public PageResponse<GrilleEvaluationDto> lister(String q, Boolean actif, int page, int size) {
        Query query = new Query();
        if (q != null && !q.isBlank()) {
            String motif = Pattern.quote(q.strip());
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("titre").regex(motif, "i"),
                    Criteria.where("description").regex(motif, "i")));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        long total = mongoTemplate.count(query, GrilleEvaluation.class);
        int taille = Math.min(Math.max(size, 1), TAILLE_MAX);
        query.with(PageRequest.of(Math.max(page, 0), taille, Sort.by("titre", "id")));
        List<GrilleEvaluationDto> contenu = mongoTemplate.find(query, GrilleEvaluation.class).stream()
                .map(mapper::toDto).toList();
        return PageResponse.of(contenu, total);
    }

    public GrilleEvaluationDto lire(String id) {
        return mapper.toDto(charger(id));
    }

    public GrilleEvaluationDto creer(GrilleEvaluationDto dto) {
        controler(dto);
        GrilleEvaluation grille = mapper.toEntity(dto);
        grille.setId(null);
        grille.setTitre(dto.getTitre().strip());
        grille.setActif(true);
        grille.setDateCreation(LocalDate.now(clock));
        return mapper.toDto(mongoTemplate.insert(grille));
    }

    /** Titre, description, périmètre et critères ; l'état et la date de création ne changent pas ici. */
    public GrilleEvaluationDto modifier(String id, GrilleEvaluationDto dto) {
        GrilleEvaluation grille = charger(id);
        verifierVersion(grille, dto.getVersion());
        controler(dto);
        mapper.updateEntityFromDto(dto, grille);
        grille.setTitre(dto.getTitre().strip());
        return mapper.toDto(mongoTemplate.save(grille));
    }

    public GrilleEvaluationDto desactiver(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        GrilleEvaluation grille = charger(id);
        if (!grille.isActif()) {
            throw new TransitionInterditeException("Cette grille est déjà désactivée.");
        }
        grille.setActif(false);
        grille.setMotifDesactivation(m);
        grille.setDesactiveParNom(currentUserProvider.currentUserNom());
        grille.setDesactiveLe(clock.instant());
        return mapper.toDto(mongoTemplate.save(grille));
    }

    public GrilleEvaluationDto reactiver(String id) {
        GrilleEvaluation grille = charger(id);
        if (grille.isActif()) {
            throw new TransitionInterditeException("Cette grille est déjà active.");
        }
        grille.setActif(true);
        grille.setMotifDesactivation(null);
        grille.setDesactiveParNom(null);
        grille.setDesactiveLe(null);
        return mapper.toDto(mongoTemplate.save(grille));
    }

    private GrilleEvaluation charger(String id) {
        GrilleEvaluation grille = mongoTemplate.findById(id, GrilleEvaluation.class);
        if (grille == null) {
            throw new ResourceNotFoundException("Grille d'évaluation introuvable : " + id);
        }
        return grille;
    }

    /** Version envoyée différente de la version en base → 409 CONFLIT_VERSION ; absente : pas de contrôle. */
    private static void verifierVersion(GrilleEvaluation grille, Long attendue) {
        if (attendue != null && !attendue.equals(grille.getVersion())) {
            throw new OptimisticLockingFailureException("Grille modifiée entre-temps : rechargez-la.");
        }
    }

    private static void controler(GrilleEvaluationDto dto) {
        if (dto.getTitre() == null || dto.getTitre().isBlank()) {
            throw new IllegalArgumentException("Titre de la grille obligatoire");
        }
        List<CritereEvaluation> criteres = dto.getCriteres() == null ? List.of() : dto.getCriteres();
        if (criteres.isEmpty()) {
            throw new IllegalArgumentException("Une grille porte au moins un critère");
        }
        Set<String> codes = new HashSet<>();
        int somme = 0;
        for (CritereEvaluation c : criteres) {
            if (c.getCode() == null || c.getCode().isBlank() || c.getLibelle() == null || c.getLibelle().isBlank()) {
                throw new IllegalArgumentException("Chaque critère a un code et un libellé");
            }
            if (!codes.add(c.getCode().strip())) {
                throw new IllegalArgumentException("Code de critère en double : " + c.getCode());
            }
            if (c.getPoids() == null || c.getPoids() < 1 || c.getPoids() > 100) {
                throw new IllegalArgumentException("Poids du critère " + c.getCode() + " : de 1 à 100");
            }
            somme += c.getPoids();
        }
        if (somme != 100) {
            throw new IllegalArgumentException("La somme des poids doit être 100 (actuellement " + somme + ")");
        }
    }
}
