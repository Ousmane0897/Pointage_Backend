package com.example.Pointage_Cleanic.controllers.finances;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementTiersRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementTiersDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.services.tiers.RapprochementTiersService;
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
 * « Cas à trancher » des fournisseurs (lot 1 / 1f, reprise 0050) : lecture en LECTURE sur {@code finances.fournisseurs},
 * décision en VALIDATION ({@code NiveauxExplicitesArchTest}). Pas de suppression.
 */
@Tag(name = "finances")
@RestController
@RequestMapping("/api/finances/rapprochements")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('finances.fournisseurs', 'LECTURE')")
public class RapprochementFournisseursController {

    private final RapprochementTiersService service;

    @GetMapping
    @Operation(operationId = "listerRapprochementFournisseurs")
    public List<RapprochementTiersDto> lister(@RequestParam(required = false) StatutRapprochement statut) {
        return service.lister(NatureRapprochement.FOURNISSEUR_TEXTE, statut);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireRapprochementFournisseur")
    public RapprochementTiersDto lire(@PathVariable String id) {
        return service.lire(NatureRapprochement.FOURNISSEUR_TEXTE, id);
    }

    @PostMapping("/{id}/decider")
    @PreAuthorize("@droits.peut('finances.fournisseurs', 'VALIDATION')")
    @Operation(operationId = "deciderRapprochementFournisseur")
    public RapprochementTiersDto decider(@PathVariable String id,
                                         @Valid @RequestBody DecisionRapprochementTiersRequest requete) {
        return service.decider(NatureRapprochement.FOURNISSEUR_TEXTE, id, requete);
    }
}
