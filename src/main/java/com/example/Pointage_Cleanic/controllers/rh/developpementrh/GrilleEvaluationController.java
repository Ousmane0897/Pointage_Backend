package com.example.Pointage_Cleanic.controllers.rh.developpementrh;

import com.example.Pointage_Cleanic.Dto.rh.DesactivationGrilleRequest;
import com.example.Pointage_Cleanic.Dto.rh.GrilleEvaluationDto;
import com.example.Pointage_Cleanic.services.rh.GrilleEvaluationService;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Grilles d'évaluation RH (correctifs e2e 1d-2) : les routes qu'appelait déjà l'écran « Grilles
 * d'évaluation » et que le serveur ne servait pas. Lecture : LECTURE sur {@code rh.evaluations} ;
 * création et modification : SAISIE ; désactivation et réactivation : VALIDATION. Pas de DELETE (D4).
 */
@PreAuthorize("@droits.peut('rh.evaluations')")
@Tag(name = "developpement-rh")
@RestController
@RequestMapping("/api/developpement-rh/evaluations/grilles")
@RequiredArgsConstructor
public class GrilleEvaluationController {

    private final GrilleEvaluationService service;

    @Operation(operationId = "listerGrillesEvaluation")
    @GetMapping
    public PageResponse<GrilleEvaluationDto> lister(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean actif,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.lister(q, actif, page, size);
    }

    @Operation(operationId = "lireGrilleEvaluation")
    @GetMapping("/{id}")
    public GrilleEvaluationDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @Operation(operationId = "creerGrilleEvaluation")
    @PostMapping
    public ResponseEntity<GrilleEvaluationDto> creer(@RequestBody GrilleEvaluationDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creer(dto));
    }

    @Operation(operationId = "modifierGrilleEvaluation")
    @PutMapping("/{id}")
    public GrilleEvaluationDto modifier(@PathVariable String id, @RequestBody GrilleEvaluationDto dto) {
        return service.modifier(id, dto);
    }

    @Operation(operationId = "desactiverGrilleEvaluation")
    @PreAuthorize("@droits.peut('rh.evaluations', 'VALIDATION')")
    @PostMapping("/{id}/desactiver")
    public GrilleEvaluationDto desactiver(@PathVariable String id, @RequestBody DesactivationGrilleRequest req) {
        return service.desactiver(id, req.motif());
    }

    @Operation(operationId = "reactiverGrilleEvaluation")
    @PreAuthorize("@droits.peut('rh.evaluations', 'VALIDATION')")
    @PostMapping("/{id}/reactiver")
    public GrilleEvaluationDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }
}
