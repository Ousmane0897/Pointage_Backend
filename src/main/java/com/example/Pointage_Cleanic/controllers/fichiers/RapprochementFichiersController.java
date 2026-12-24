package com.example.Pointage_Cleanic.controllers.fichiers;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementFichierRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementFichierDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.services.fichiers.RapprochementFichiersService;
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
 * « Fichiers à vérifier » de la reprise 0055 (lot 1 / 1i, Q4 : écran commun). Le droit se déduit du
 * propriétaire de chaque fichier ({@code ControleAccesFichier}) : la liste ne montre que les fichiers que
 * le compte peut lire ; la décision exige VALIDATION sur le module du propriétaire, vérifiée par le
 * service ({@code NiveauxExplicitesArchTest}). Pas de suppression.
 */
@Tag(name = "fichiers")
@RestController
@RequestMapping("/api/fichiers/rapprochements")
@RequiredArgsConstructor
@PreAuthorize("@droits.connecte()")
public class RapprochementFichiersController {

    private final RapprochementFichiersService service;

    @GetMapping
    @Operation(operationId = "listerFichiersAVerifier")
    public List<RapprochementFichierDto> lister(@RequestParam(required = false) StatutRapprochement statut) {
        return service.lister(statut);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireFichierAVerifier")
    public RapprochementFichierDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @PostMapping("/{id}/decider")
    @PreAuthorize("@droits.verifieParLeService('VALIDATION')")
    @Operation(operationId = "deciderFichierAVerifier")
    public RapprochementFichierDto decider(@PathVariable String id,
                                           @Valid @RequestBody DecisionRapprochementFichierRequest requete) {
        return service.decider(id, requete);
    }
}
