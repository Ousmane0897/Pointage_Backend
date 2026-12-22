package com.example.Pointage_Cleanic.controllers.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.FournisseurReferenceDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielFournisseurLecture;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Référentiel fournisseur en lecture (lot 1 / 1f, D8) : sélecteurs du bon d'entrée, de l'article
 * (fournisseur principal) et de la réception chimie. Lecture seule, recherche côté serveur.
 */
@RestController
@RequestMapping("/api/referentiels/fournisseurs")
@RequiredArgsConstructor
@Tag(name = "referentiels")
@PreAuthorize(DroitsExpr.REFERENTIEL_FOURNISSEURS)
public class ReferentielFournisseursController {

    private final ReferentielFournisseurLecture lecture;

    @GetMapping
    @Operation(operationId = "rechercherFournisseursReferentiel")
    public PageResponse<FournisseurReferenceDto> rechercher(@RequestParam(required = false) String q,
                                                       @RequestParam(defaultValue = "true") Boolean actif,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "50") int size) {
        return lecture.rechercher(q, actif, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireFournisseurReferentiel")
    public FournisseurReferenceDto parId(@PathVariable String id) {
        return lecture.parId(id);
    }
}
