package com.example.Pointage_Cleanic.controllers.referentiels;

import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.referentiels.IdentiteEmployeDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielEmployeLecture;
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
 * Référentiel employé en lecture (lot 1 / 1d, D8) : sélecteurs de Stock, Terrain, Chimie et RH.
 * Projection {@link IdentiteEmployeDto}, coordonnées masquées par la règle fixe {@code COORDONNEES},
 * périmètre du compte appliqué. La fiche complète reste sous {@code /api/gestion-personnel/employes}.
 */
@RestController
@RequestMapping("/api/referentiels/employes")
@RequiredArgsConstructor
@Tag(name = "referentiels")
@PreAuthorize(DroitsExpr.REFERENTIEL_EMPLOYES)
public class ReferentielEmployesController {

    private final ReferentielEmployeLecture lecture;

    @GetMapping
    @Operation(operationId = "rechercherEmployesReferentiel")
    public PageResponse<IdentiteEmployeDto> rechercher(@RequestParam(required = false) String q,
                                                       @RequestParam(required = false) String departement,
                                                       @RequestParam(required = false) String statut,
                                                       @RequestParam(required = false) String siteId,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "50") int size) {
        return lecture.rechercher(q, departement, statut, siteId, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireEmployeReferentiel")
    public IdentiteEmployeDto parId(@PathVariable String id) {
        return lecture.parId(id);
    }
}
