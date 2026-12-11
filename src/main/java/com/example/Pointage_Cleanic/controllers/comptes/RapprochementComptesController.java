package com.example.Pointage_Cleanic.controllers.comptes;

import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementCompteRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementCompteDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.services.comptes.RapprochementComptesService;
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
 * Paramètres et accès › Rapprochement des comptes (lot 1 / 1d) : comptes sans fiche du Personnel
 * laissés par la migration 0034. Lecture : {@code parametres.utilisateurs} en LECTURE ; décision :
 * VALIDATION (route de décision, {@code NiveauxExplicitesArchTest}).
 */
@Tag(name = "rapprochements")
@RestController
@RequestMapping("/api/parametres/rapprochements/comptes")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('parametres.utilisateurs', 'LECTURE')")
public class RapprochementComptesController {

    private final RapprochementComptesService service;

    @GetMapping
    @Operation(operationId = "listerRapprochementsComptes")
    public List<RapprochementCompteDto> lister(@RequestParam(required = false) StatutRapprochement statut) {
        return service.lister(statut);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireRapprochementCompte")
    public RapprochementCompteDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @PostMapping("/{id}/decider")
    @PreAuthorize("@droits.peut('parametres.utilisateurs', 'VALIDATION')")
    @Operation(operationId = "deciderRapprochementCompte")
    public RapprochementCompteDto decider(@PathVariable String id, @Valid @RequestBody DecisionRapprochementCompteRequest requete) {
        return service.decider(id, requete);
    }
}
