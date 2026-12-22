package com.example.Pointage_Cleanic.controllers.rh.paie;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementGrilleRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementGrilleDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.services.rh.RapprochementGrilleService;
import io.swagger.v3.oas.annotations.Operation;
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
 * « Cas à trancher » des champs de paie personnels des grilles (lot 1 / 1f, migration 0052) : lecture
 * en LECTURE sur {@code rh.grilleSalariale}, décision en VALIDATION ({@code NiveauxExplicitesArchTest}).
 * Pas de suppression.
 */
@Tag(name = "paie")
@RestController
@RequestMapping("/api/paie/grille-salariale/rapprochements")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('rh.grilleSalariale', 'LECTURE')")
public class RapprochementGrilleController {

    private final RapprochementGrilleService service;

    @GetMapping
    @Operation(operationId = "listerRapprochementsGrille")
    public List<RapprochementGrilleDto> lister(@RequestParam(required = false) StatutRapprochement statut) {
        return service.lister(statut);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireRapprochementGrille")
    public RapprochementGrilleDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @PostMapping("/{id}/decider")
    @PreAuthorize("@droits.peut('rh.grilleSalariale', 'VALIDATION')")
    @Operation(operationId = "deciderRapprochementGrille")
    public RapprochementGrilleDto decider(@PathVariable String id,
                                          @Valid @RequestBody DecisionRapprochementGrilleRequest requete) {
        return service.decider(id, requete);
    }
}
