package com.example.Pointage_Cleanic.controllers.rh.developpementrh;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.rh.AutoEvaluationRequest;
import com.example.Pointage_Cleanic.Dto.rh.EvaluationManagerRequest;
import com.example.Pointage_Cleanic.Dto.rh.EvaluationPeriodiqueDto;
import com.example.Pointage_Cleanic.Dto.rh.ValidationEvaluationRequest;
import com.example.Pointage_Cleanic.Enum.rh.StatutEvaluation;
import com.example.Pointage_Cleanic.services.rh.EvaluationPeriodiqueService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@PreAuthorize("@droits.peut('rh.evaluations')")
@Tag(name = "developpement-rh")
@RestController
@RequestMapping("/api/developpement-rh/evaluations")
@RequiredArgsConstructor
public class EvaluationPeriodiqueController {

    private final EvaluationPeriodiqueService evaluationService;

    @Operation(operationId = "createEvaluation")
    @PostMapping
    public ResponseEntity<EvaluationPeriodiqueDto> create(@RequestBody EvaluationPeriodiqueDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(evaluationService.create(dto));
    }

    @Operation(operationId = "searchEvaluation")
    @GetMapping
    public ResponseEntity<List<EvaluationPeriodiqueDto>> search(
            @RequestParam(required = false) String employeId,
            @RequestParam(required = false) String departement,
            @RequestParam(required = false) String periode,
            @RequestParam(required = false) StatutEvaluation statut
    ) {
        return ResponseEntity.ok(evaluationService.search(employeId, departement, periode, statut));
    }

    @Operation(operationId = "getByIdEvaluation")
    @GetMapping("/{id}")
    public ResponseEntity<EvaluationPeriodiqueDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(evaluationService.getById(id));
    }

    @Operation(operationId = "updateEvaluation")
    @PutMapping("/{id}")
    public ResponseEntity<EvaluationPeriodiqueDto> update(
            @PathVariable String id, @RequestBody EvaluationPeriodiqueDto dto
    ) {
        return ResponseEntity.ok(evaluationService.update(id, dto));
    }

    @Operation(operationId = "deleteEvaluation")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        evaluationService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "autoEvaluerEvaluation")
    @PutMapping("/{id}/auto-evaluer")
    public ResponseEntity<EvaluationPeriodiqueDto> autoEvaluer(
            @PathVariable String id, @RequestBody AutoEvaluationRequest req
    ) {
        return ResponseEntity.ok(evaluationService.autoEvaluer(id, req));
    }

    @Operation(operationId = "evaluerManagerEvaluation")
    @PutMapping("/{id}/evaluer-manager")
    public ResponseEntity<EvaluationPeriodiqueDto> evaluerManager(
            @PathVariable String id, @RequestBody EvaluationManagerRequest req
    ) {
        return ResponseEntity.ok(evaluationService.evaluerManager(id, req));
    }

    @PreAuthorize("@droits.peut('rh.evaluations', 'VALIDATION')")
    @Operation(operationId = "validerEvaluation")
    @PutMapping("/{id}/valider")
    public ResponseEntity<EvaluationPeriodiqueDto> valider(
            @PathVariable String id, @RequestBody ValidationEvaluationRequest req
    ) {
        return ResponseEntity.ok(evaluationService.valider(id, req));
    }
}