package com.example.Pointage_Cleanic.controllers.rh.developpementrh;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.rh.BesoinFormationDto;
import com.example.Pointage_Cleanic.Enum.rh.PrioriteBesoin;
import com.example.Pointage_Cleanic.Enum.rh.StatutBesoin;
import com.example.Pointage_Cleanic.services.rh.BesoinFormationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Besoins de formation — sous-ressource des formations.
 *
 * <p>⚠ Ce contrôleur était mappé sur {@code /api/developpement-rh/tableau-bord} : les besoins
 * étaient donc inatteignables sous l'URL que le front appelle, et son {@code GET} de base répondait
 * à la place du tableau de bord RH. Le chemin ci-dessous est celui du client déployé
 * ({@code formation.service.ts}), seul contrat qui fasse foi.
 *
 * <p>Le segment littéral {@code besoins} prime sur le {@code /{id}} de {@code FormationController},
 * qui partage la base {@code /formations} : Spring ordonne les patterns du plus spécifique au moins
 * spécifique.
 */
@PreAuthorize("@droits.peut('rh.formations')")
@Tag(name = "developpement-rh")
@RestController
@RequestMapping("/api/developpement-rh/formations/besoins")
@RequiredArgsConstructor
public class BesoinFormationController {

    private final BesoinFormationService besoinFormationService;

    @Operation(operationId = "createBesoinFormation")
    @PostMapping
    public ResponseEntity<BesoinFormationDto> create(@RequestBody BesoinFormationDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(besoinFormationService.create(dto));
    }

    @Operation(operationId = "searchBesoinFormation")
    @GetMapping
    public ResponseEntity<List<BesoinFormationDto>> search(
            @RequestParam(required = false) String departement,
            @RequestParam(required = false) PrioriteBesoin priorite,
            @RequestParam(required = false) StatutBesoin statut
    ) {
        return ResponseEntity.ok(besoinFormationService.search(departement, priorite, statut));
    }

    @Operation(operationId = "getByIdBesoinFormation")
    @GetMapping("/{id}")
    public ResponseEntity<BesoinFormationDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(besoinFormationService.getById(id));
    }

    @Operation(operationId = "getByEmployeBesoinFormation")
    @GetMapping("/employe/{employeId}")
    public ResponseEntity<List<BesoinFormationDto>> getByEmploye(@PathVariable String employeId) {
        return ResponseEntity.ok(besoinFormationService.getByEmploye(employeId));
    }

    @Operation(operationId = "updateBesoinFormation")
    @PutMapping("/{id}")
    public ResponseEntity<BesoinFormationDto> update(
            @PathVariable String id, @RequestBody BesoinFormationDto dto
    ) {
        return ResponseEntity.ok(besoinFormationService.update(id, dto));
    }

    @Operation(operationId = "changerStatutBesoinFormation")
    @PutMapping("/{id}/statut")
    public ResponseEntity<BesoinFormationDto> changerStatut(
            @PathVariable String id, @RequestBody Map<String, String> body
    ) {
        StatutBesoin statut = StatutBesoin.valueOf(body.get("statut"));
        return ResponseEntity.ok(besoinFormationService.changerStatut(id, statut));
    }

    @Operation(operationId = "deleteBesoinFormation")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        besoinFormationService.delete(id);
        return ResponseEntity.noContent().build();
    }
}