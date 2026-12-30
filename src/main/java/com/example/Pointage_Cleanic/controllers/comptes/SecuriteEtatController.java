package com.example.Pointage_Cleanic.controllers.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.EtatSecuriteDto;
import com.example.Pointage_Cleanic.services.comptes.EtatSecuriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * État de la sécurité (lot 1 / 1k, B6) : fournisseur SMS, double authentification demandée ou
 * effective, comptes sans numéro, comptes DIRECTION avec numéro. Lecture seule.
 */
@Tag(name = "parametres-securite")
@RestController
@RequestMapping("/api/parametres/securite")
@RequiredArgsConstructor
public class SecuriteEtatController {

    private final EtatSecuriteService service;

    @PreAuthorize("@droits.peutUnParmi('parametres.utilisateurs', 'parametres.supervision')")
    @Operation(operationId = "lireEtatSecurite")
    @GetMapping("/etat")
    public EtatSecuriteDto etat() {
        return service.etat();
    }
}
