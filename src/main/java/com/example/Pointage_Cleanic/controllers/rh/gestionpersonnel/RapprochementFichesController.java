package com.example.Pointage_Cleanic.controllers.rh.gestionpersonnel;

import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementFicheRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementFicheDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.services.rh.RapprochementFichesService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Gestion du personnel › Cas à trancher (lot 1 / 1d) : doublons probables, fiches legacy, libellés
 * de site laissés par les migrations 0030 à 0032. Lecture : {@code rh.dossierEmploye} en LECTURE ;
 * décision : VALIDATION (écart 6 ; {@code NiveauxExplicitesArchTest}).
 */
@Tag(name = "rapprochements")
@RestController
@RequestMapping("/api/gestion-personnel/rapprochements")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('rh.dossierEmploye', 'LECTURE')")
public class RapprochementFichesController {

    private final RapprochementFichesService service;

    @GetMapping
    @Operation(operationId = "listerRapprochementsFiches")
    public List<RapprochementFicheDto> lister(@RequestParam(required = false) StatutRapprochement statut,
                                              @RequestParam(required = false) NatureRapprochement nature) {
        return service.lister(statut, nature);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireRapprochementFiche")
    public RapprochementFicheDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @PostMapping("/{id}/decider")
    @PreAuthorize("@droits.peut('rh.dossierEmploye', 'VALIDATION')")
    @Operation(operationId = "deciderRapprochementFiche")
    public RapprochementFicheDto decider(@PathVariable String id, @Valid @RequestBody DecisionRapprochementFicheRequest requete) {
        return service.decider(id, requete);
    }
}
