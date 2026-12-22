package com.example.Pointage_Cleanic.controllers.finances;

import com.example.Pointage_Cleanic.Dto.finances.FournisseurDto;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.services.finances.FournisseurService;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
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
 * Fournisseurs (lot 1 / 1f, D8) : fiches tenues par les Finances (CDC §3, §11.5), sous
 * {@code finances.fournisseurs} ; lecture LECTURE, écriture SAISIE, désactivation et réactivation
 * TOUT. Pas de suppression. Les autres modules lisent {@code /api/referentiels/fournisseurs}.
 */
@RestController
@RequestMapping("/api/finances/fournisseurs")
@RequiredArgsConstructor
@Tag(name = "finances")
@PreAuthorize("@droits.peut('finances.fournisseurs')")
public class FournisseurController {

    private final FournisseurService service;

    @GetMapping
    @Operation(operationId = "listerFournisseurs")
    public PageResponse<FournisseurDto> lister(@RequestParam(required = false) String q,
                                               @RequestParam(required = false) Boolean actif,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "50") int size) {
        return service.lister(q, actif, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireFournisseur")
    public FournisseurDto parId(@PathVariable String id) {
        return service.parId(id);
    }

    @PostMapping
    @Operation(operationId = "creerFournisseur")
    public ResponseEntity<FournisseurDto> creer(@RequestBody FournisseurDto dto) {
        return ResponseEntity.status(201).body(service.creer(dto));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "modifierFournisseur")
    public FournisseurDto modifier(@PathVariable String id, @RequestBody FournisseurDto dto) {
        return service.modifier(id, dto);
    }

    @PostMapping("/{id}/desactiver")
    @PreAuthorize("@droits.peut('finances.fournisseurs', 'TOUT')")
    @Operation(operationId = "desactiverFournisseur")
    public FournisseurDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PostMapping("/{id}/reactiver")
    @PreAuthorize("@droits.peut('finances.fournisseurs', 'TOUT')")
    @Operation(operationId = "reactiverFournisseur")
    public FournisseurDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }
}
