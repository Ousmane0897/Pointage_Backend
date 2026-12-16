package com.example.Pointage_Cleanic.controllers.referentiels;

import com.example.Pointage_Cleanic.Dto.stockv2.MagasinDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.stockv2.MagasinService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Référentiel magasin en lecture (lot 1 / 1e, D8) : sélecteurs des modules qui lisent les articles
 * (mêmes lecteurs que {@code /api/referentiels/articles}). Actifs par défaut.
 */
@RestController
@RequestMapping("/api/referentiels/magasins")
@RequiredArgsConstructor
@Tag(name = "referentiels")
@PreAuthorize(DroitsExpr.REFERENTIEL_ARTICLES)
public class ReferentielMagasinsController {

    private final MagasinService service;

    @GetMapping
    @Operation(operationId = "rechercherMagasinsReferentiel")
    public List<MagasinDto> lister(@RequestParam(defaultValue = "true") Boolean actif,
                                   @RequestParam(required = false) String type) {
        return service.lister(actif, type);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireMagasinReferentiel")
    public MagasinDto parId(@PathVariable String id) {
        return service.parId(id);
    }
}
