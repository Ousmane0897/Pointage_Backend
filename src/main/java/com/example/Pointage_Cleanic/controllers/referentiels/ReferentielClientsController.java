package com.example.Pointage_Cleanic.controllers.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.ClientReferenceDto;
import com.example.Pointage_Cleanic.Dto.referentiels.ResolutionClientDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielClientLecture;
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
 * Référentiel client en lecture (lot 1 / 1f, D8) : sélecteurs de la fiche site (Terrain), du bon de
 * sortie et du chantier (Stock). Lecture seule, recherche côté serveur.
 */
@RestController
@RequestMapping("/api/referentiels/clients")
@RequiredArgsConstructor
@Tag(name = "referentiels")
@PreAuthorize(DroitsExpr.REFERENTIEL_CLIENTS)
public class ReferentielClientsController {

    private final ReferentielClientLecture lecture;

    @GetMapping
    @Operation(operationId = "rechercherClientsReferentiel")
    public PageResponse<ClientReferenceDto> rechercher(@RequestParam(required = false) String q,
                                                       @RequestParam(defaultValue = "true") Boolean actif,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "50") int size) {
        return lecture.rechercher(q, actif, page, size);
    }

    /** Import Excel des sites : rattache la raison sociale d'une ligne à une seule fiche active, sinon erreur. */
    @GetMapping("/resoudre")
    @Operation(operationId = "resoudreClientReferentiel")
    public ResolutionClientDto resoudre(@RequestParam String raisonSociale) {
        return lecture.resoudre(raisonSociale);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireClientReferentiel")
    public ClientReferenceDto parId(@PathVariable String id) {
        return lecture.parId(id);
    }
}
