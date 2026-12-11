package com.example.Pointage_Cleanic.controllers.referentiels;

import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.referentiels.SiteReferenceDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielSiteLecture;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Référentiel site en lecture (lot 1 / 1d, D8) : sélecteurs de RH, Stock, Terrain et Chimie.
 * Lecture seule ; périmètre du compte appliqué.
 */
@RestController
@RequestMapping("/api/referentiels/sites")
@RequiredArgsConstructor
@Tag(name = "referentiels")
@PreAuthorize(DroitsExpr.REFERENTIEL_SITES)
public class ReferentielSitesController {

    private final ReferentielSiteLecture lecture;

    @GetMapping
    @Operation(operationId = "rechercherSitesReferentiel")
    public PageResponse<SiteReferenceDto> rechercher(@RequestParam(required = false) String q,
                                                     @RequestParam(defaultValue = "true") Boolean actif,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "50") int size) {
        return lecture.rechercher(q, actif, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireSiteReferentiel")
    public SiteReferenceDto parId(@PathVariable String id) {
        return lecture.parId(id);
    }
}
