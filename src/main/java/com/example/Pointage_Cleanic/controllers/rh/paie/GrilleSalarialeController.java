package com.example.Pointage_Cleanic.controllers.rh.paie;

import com.example.Pointage_Cleanic.Dto.parametres.MotifRequest;
import com.example.Pointage_Cleanic.Dto.rh.CategorieProfessionnelleDto;
import com.example.Pointage_Cleanic.Dto.rh.VersionGrilleRequest;
import com.example.Pointage_Cleanic.Enum.rh.RegimeIpres;
import com.example.Pointage_Cleanic.services.rh.CategorieProfessionnelleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Grille des salaires (RH 6.3 ; lot 1 / 1f : versions datées, désactivation motivée, plus de
 * suppression). Lecture : {@code rh.grilleSalariale} ou {@code rh.calculBulletin} ; écriture et
 * versions : SAISIE (rémunération sous {@code SALAIRES}) ; annulation d'une version : VALIDATION ;
 * désactivation et réactivation : TOUT (comme les référentiels).
 */
@Tag(name = "paie")
@PreAuthorize("@droits.peut('rh.grilleSalariale')")
@RestController
@RequestMapping("/api/paie/grille-salariale")
@RequiredArgsConstructor
public class GrilleSalarialeController {

    private final CategorieProfessionnelleService categorieProfessionnelleService;

    @PreAuthorize("@droits.peutUnParmi('rh.grilleSalariale', 'rh.calculBulletin')")
    @GetMapping
    @Operation(operationId = "listerGrillesSalariales")
    public ResponseEntity<List<CategorieProfessionnelleDto>> getAll(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) RegimeIpres regimeIpres,
            @RequestParam(required = false) Boolean actif,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(categorieProfessionnelleService.getAll(q, regimeIpres, actif, date));
    }

    @PreAuthorize("@droits.peutUnParmi('rh.grilleSalariale', 'rh.calculBulletin')")
    @GetMapping("/{id}")
    @Operation(operationId = "lireGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> getById(
            @PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(categorieProfessionnelleService.getById(id, date));
    }

    @PostMapping
    @Operation(operationId = "creerGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> create(@RequestBody CategorieProfessionnelleDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(categorieProfessionnelleService.create(dto));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "modifierGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> update(
            @PathVariable String id,
            @RequestBody CategorieProfessionnelleDto dto
    ) {
        return ResponseEntity.ok(categorieProfessionnelleService.update(id, dto));
    }

    @PostMapping("/{id}/versions")
    @PreAuthorize("@droits.peut('rh.grilleSalariale', 'SAISIE')")
    @Operation(operationId = "programmerVersionGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> programmerVersion(@PathVariable String id,
                                                                        @RequestBody VersionGrilleRequest requete) {
        return ResponseEntity.status(HttpStatus.CREATED).body(categorieProfessionnelleService.programmerVersion(id, requete));
    }

    @PostMapping("/{id}/versions/{numero}/annuler")
    @PreAuthorize("@droits.peut('rh.grilleSalariale', 'VALIDATION')")
    @Operation(operationId = "annulerVersionGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> annulerVersion(@PathVariable String id, @PathVariable int numero,
                                                                     @RequestBody MotifRequest requete) {
        return ResponseEntity.ok(categorieProfessionnelleService.annulerVersion(id, numero, requete.motif()));
    }

    @PostMapping("/{id}/desactiver")
    @PreAuthorize("@droits.peut('rh.grilleSalariale', 'TOUT')")
    @Operation(operationId = "desactiverGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> desactiver(@PathVariable String id,
                                                                 @RequestBody MotifRequest requete) {
        return ResponseEntity.ok(categorieProfessionnelleService.desactiver(id, requete.motif()));
    }

    @PostMapping("/{id}/reactiver")
    @PreAuthorize("@droits.peut('rh.grilleSalariale', 'TOUT')")
    @Operation(operationId = "reactiverGrilleSalariale")
    public ResponseEntity<CategorieProfessionnelleDto> reactiver(@PathVariable String id) {
        return ResponseEntity.ok(categorieProfessionnelleService.reactiver(id));
    }
}
