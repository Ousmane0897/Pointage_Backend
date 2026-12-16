package com.example.Pointage_Cleanic.controllers.stockv2;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import io.swagger.v3.oas.annotations.Operation;

import com.example.Pointage_Cleanic.Dto.stockv2.CategoriePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.CategorieStockDto;
import com.example.Pointage_Cleanic.services.stockv2.CategorieStockService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@PreAuthorize("@droits.peutUnParmi('stock.*')")
@Tag(name = "stock")
@RestController
@RequestMapping("/api/stock/categories")
@RequiredArgsConstructor
public class CategorieStockController {

    private final CategorieStockService service;

    @GetMapping("/racines")
    @Operation(operationId = "listerCategoriesRacines")
    public ResponseEntity<List<CategorieStockDto>> racines() {
        return ResponseEntity.ok(service.racines());
    }

    @GetMapping("/enfants")
    @Operation(operationId = "listerCategoriesEnfants")
    public ResponseEntity<List<CategorieStockDto>> enfants(@RequestParam String parentId) {
        return ResponseEntity.ok(service.enfants(parentId));
    }

    @GetMapping
    @Operation(operationId = "listerCategoriesArticles")
    public ResponseEntity<List<CategorieStockDto>> liste() {
        return ResponseEntity.ok(service.liste());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireCategorieArticle")
    public ResponseEntity<CategorieStockDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PreAuthorize("@droits.peut('stock.catalogue')")
    @PostMapping
    @Operation(operationId = "creerCategorieArticle")
    public ResponseEntity<CategorieStockDto> create(@RequestBody CategoriePayload payload) {
        return ResponseEntity.ok(service.create(payload));
    }

    @PreAuthorize("@droits.peut('stock.catalogue')")
    @PutMapping("/{id}")
    @Operation(operationId = "modifierCategorieArticle")
    public ResponseEntity<CategorieStockDto> update(@PathVariable String id, @RequestBody CategoriePayload payload) {
        return ResponseEntity.ok(service.update(id, payload));
    }

    /** Une catégorie ne se supprime pas (lot 1 / 1e) : elle se désactive, avec un motif tracé. */
    @PreAuthorize("@droits.peut('stock.catalogue', 'TOUT')")
    @PostMapping("/{id}/desactiver")
    @Operation(operationId = "desactiverCategorieArticle")
    public CategorieStockDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PreAuthorize("@droits.peut('stock.catalogue', 'TOUT')")
    @PostMapping("/{id}/reactiver")
    @Operation(operationId = "reactiverCategorieArticle")
    public CategorieStockDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }
}
