package com.example.Pointage_Cleanic.controllers.rh.developpementrh;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.rh.AlerteRecidiveDto;
import com.example.Pointage_Cleanic.Dto.rh.SanctionDto;
import com.example.Pointage_Cleanic.Enum.rh.StatutSanction;
import com.example.Pointage_Cleanic.Enum.rh.TypeSanction;
import com.example.Pointage_Cleanic.services.rh.SanctionService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@PreAuthorize("@droits.peut('rh.sanctions')")
@Tag(name = "developpement-rh")
@RestController
@RequestMapping("/api/developpement-rh/sanctions")
@RequiredArgsConstructor
public class SanctionController {

    private final SanctionService sanctionService;

    @Operation(operationId = "createSanction")
    @PostMapping
    public ResponseEntity<SanctionDto> create(@RequestBody SanctionDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sanctionService.create(dto));
    }

    @Operation(operationId = "searchSanction")
    @GetMapping
    public ResponseEntity<List<SanctionDto>> search(
            @RequestParam(required = false) String employeId,
            @RequestParam(required = false) TypeSanction type,
            @RequestParam(required = false) StatutSanction statut,
            @RequestParam(required = false) String departement,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin
    ) {
        return ResponseEntity.ok(
                sanctionService.search(employeId, type, statut, departement, dateDebut, dateFin));
    }

    @Operation(operationId = "getByIdSanction")
    @GetMapping("/{id}")
    public ResponseEntity<SanctionDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(sanctionService.getById(id));
    }

    @Operation(operationId = "updateSanction")
    @PutMapping("/{id}")
    public ResponseEntity<SanctionDto> update(@PathVariable String id, @RequestBody SanctionDto dto) {
        return ResponseEntity.ok(sanctionService.update(id, dto));
    }

    @Operation(operationId = "changerStatutSanction")
    @PutMapping("/{id}/statut")
    public ResponseEntity<SanctionDto> changerStatut(
            @PathVariable String id, @RequestBody Map<String, String> body
    ) {
        StatutSanction statut = StatutSanction.valueOf(body.get("statut"));
        return ResponseEntity.ok(sanctionService.changerStatut(id, statut));
    }

    @Operation(operationId = "deleteSanction")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        sanctionService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "historiqueSanction")
    @GetMapping("/historique/{employeId}")
    public ResponseEntity<List<SanctionDto>> historique(@PathVariable String employeId) {
        return ResponseEntity.ok(sanctionService.historique(employeId));
    }

    @Operation(operationId = "alertesRecidiveSanction")
    @GetMapping("/alertes-recidive")
    public ResponseEntity<List<AlerteRecidiveDto>> alertesRecidive() {
        return ResponseEntity.ok(sanctionService.alertesRecidive());
    }
}