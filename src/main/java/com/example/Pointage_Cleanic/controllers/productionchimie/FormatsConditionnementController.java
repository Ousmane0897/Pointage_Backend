package com.example.Pointage_Cleanic.controllers.productionchimie;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.productionchimie.FormatConditionnementDto;
import com.example.Pointage_Cleanic.Enum.TypeContenant;
import com.example.Pointage_Cleanic.services.productionchimie.FormatConditionnementService;
import com.example.Pointage_Cleanic.util.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import io.swagger.v3.oas.annotations.Operation;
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
@RequestMapping("/api/production-chimie/formats-conditionnement")
@RequiredArgsConstructor
public class FormatsConditionnementController {

    private final FormatConditionnementService service;

    @GetMapping
    @Operation(operationId = "listerFormatsConditionnement")
    public ResponseEntity<PageResponse<FormatConditionnementDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TypeContenant typeContenant,
            @RequestParam(required = false) Boolean actif
    ) {
        return ResponseEntity.ok(service.list(page, size, q, typeContenant, actif));
    }

    @GetMapping("/actifs")
    @Operation(operationId = "listerFormatsConditionnementActifs")
    public ResponseEntity<List<FormatConditionnementDto>> listActifs() {
        return ResponseEntity.ok(service.listActifs());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireFormatConditionnement")
    public ResponseEntity<FormatConditionnementDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PreAuthorize("@droits.peut('productionChimie.conditionnement')")
    @PostMapping
    @Operation(operationId = "creerFormatConditionnement")
    public ResponseEntity<FormatConditionnementDto> create(@Valid @RequestBody FormatConditionnementDto dto) {
        return ResponseEntity.status(201).body(service.create(dto));
    }

    @PreAuthorize("@droits.peut('productionChimie.conditionnement')")
    @PutMapping("/{id}")
    @Operation(operationId = "modifierFormatConditionnement")
    public ResponseEntity<FormatConditionnementDto> update(
            @PathVariable String id,
            @Valid @RequestBody FormatConditionnementDto dto
    ) {
        return ResponseEntity.ok(service.update(id, dto));
    }

    /** Plus de suppression (lot 1 / 1e, D4) : désactivation motivée, même droit que l'ancien DELETE. */
    @PreAuthorize("@droits.peut('productionChimie.conditionnement')")
    @PostMapping("/{id}/desactiver")
    @Operation(operationId = "desactiverFormatConditionnement")
    public FormatConditionnementDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PreAuthorize("@droits.peut('productionChimie.conditionnement')")
    @PostMapping("/{id}/reactiver")
    @Operation(operationId = "reactiverFormatConditionnement")
    public FormatConditionnementDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }
}