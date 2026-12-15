package com.example.Pointage_Cleanic.controllers.productionchimie;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.productionchimie.ComparaisonVersions;
import com.example.Pointage_Cleanic.Dto.productionchimie.FicheFormulationDto;
import com.example.Pointage_Cleanic.Dto.productionchimie.RestaurerVersionPayload;
import com.example.Pointage_Cleanic.Enum.StatutFormulation;
import com.example.Pointage_Cleanic.services.productionchimie.FormulationService;
import com.example.Pointage_Cleanic.util.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@PreAuthorize("@droits.peutUnParmi('productionChimie.*')")
@Tag(name = "production-chimie")
@RestController
@RequestMapping("/api/production-chimie/formulations")
@RequiredArgsConstructor
public class FormulationsController {

    private final FormulationService service;

    @GetMapping
    @Operation(operationId = "listerFormulations")
    public ResponseEntity<PageResponse<FicheFormulationDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) StatutFormulation statut
    ) {
        return ResponseEntity.ok(service.list(page, size, q, statut));
    }

    @GetMapping("/validees")
    @Operation(operationId = "listerFormulationsValidees")
    public ResponseEntity<List<FicheFormulationDto>> listValidees() {
        return ResponseEntity.ok(service.listValidees());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireFormulation")
    public ResponseEntity<FicheFormulationDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PreAuthorize("@droits.peut('productionChimie.formulations')")
    @PostMapping
    @Operation(operationId = "creerFormulation")
    public ResponseEntity<FicheFormulationDto> create(@Valid @RequestBody FicheFormulationDto dto) {
        return ResponseEntity.status(201).body(service.create(dto));
    }

    @PreAuthorize("@droits.peut('productionChimie.formulations')")
    @PutMapping("/{id}")
    @Operation(operationId = "modifierFormulation")
    public ResponseEntity<FicheFormulationDto> update(
            @PathVariable String id,
            @Valid @RequestBody FicheFormulationDto dto
    ) {
        return ResponseEntity.ok(service.update(id, dto));
    }

    @PreAuthorize("@droits.peut('productionChimie.formulations')")
    @DeleteMapping("/{id}")
    @Operation(operationId = "supprimerFormulation")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("@droits.peut('productionChimie.formulations')")
    @PostMapping("/{id}/versions/{numero}/restaurer")
    @Operation(operationId = "restaurerVersionFormulation")
    public ResponseEntity<FicheFormulationDto> restaurer(
            @PathVariable String id,
            @PathVariable Integer numero,
            @RequestBody(required = false) RestaurerVersionPayload payload
    ) {
        return ResponseEntity.ok(service.restaurerVersion(id, numero, payload));
    }

    @GetMapping("/{id}/versions/comparer")
    @Operation(operationId = "comparerVersionsFormulation")
    public ResponseEntity<ComparaisonVersions> comparer(
            @PathVariable String id,
            @RequestParam Integer v1,
            @RequestParam Integer v2
    ) {
        return ResponseEntity.ok(service.comparerVersions(id, v1, v2));
    }
}