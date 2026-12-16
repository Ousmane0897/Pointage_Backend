package com.example.Pointage_Cleanic.controllers.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.MagasinDto;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.services.stockv2.MagasinService;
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

import java.util.List;

/**
 * Magasins (lot 1 / 1e, D8, Q5) : tenus par le Stock, sous {@code stock.catalogue} (écart E4) ;
 * lecture LECTURE, écriture SAISIE. Pas de suppression.
 */
@RestController
@RequestMapping("/api/stock/magasins")
@RequiredArgsConstructor
@Tag(name = "stock")
@PreAuthorize("@droits.peut('stock.catalogue')")
public class MagasinController {

    private final MagasinService service;

    @GetMapping
    @Operation(operationId = "listerMagasins")
    public List<MagasinDto> lister(@RequestParam(required = false) Boolean actif,
                                   @RequestParam(required = false) String type) {
        return service.lister(actif, type);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireMagasin")
    public MagasinDto parId(@PathVariable String id) {
        return service.parId(id);
    }

    @PostMapping
    @Operation(operationId = "creerMagasin")
    public ResponseEntity<MagasinDto> creer(@RequestBody MagasinDto dto) {
        return ResponseEntity.status(201).body(service.creer(dto));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "modifierMagasin")
    public MagasinDto modifier(@PathVariable String id, @RequestBody MagasinDto dto) {
        return service.modifier(id, dto);
    }

    @PostMapping("/{id}/desactiver")
    @Operation(operationId = "desactiverMagasin")
    public MagasinDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PostMapping("/{id}/reactiver")
    @Operation(operationId = "reactiverMagasin")
    public MagasinDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }
}
