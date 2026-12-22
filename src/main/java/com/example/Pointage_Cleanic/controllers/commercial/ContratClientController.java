package com.example.Pointage_Cleanic.controllers.commercial;

import com.example.Pointage_Cleanic.Dto.commercial.ContratClientDto;
import com.example.Pointage_Cleanic.Dto.commercial.FinContratPayload;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.services.commercial.ContratClientService;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contrats clients (lot 1 / 1f, D8) sous {@code commercial.contrats} : lecture LECTURE, brouillon
 * (création, modification, abandon) SAISIE ; validation, fin et annulation VALIDATION (Responsable
 * Commercial, Direction). Pas de suppression.
 */
@RestController
@RequestMapping("/api/commercial/contrats")
@RequiredArgsConstructor
@Tag(name = "commercial")
@PreAuthorize("@droits.peut('commercial.contrats')")
public class ContratClientController {

    private final ContratClientService service;

    @GetMapping
    @Operation(operationId = "listerContratsClients")
    public PageResponse<ContratClientDto> lister(@RequestParam(required = false) String q,
                                                 @RequestParam(required = false) String clientId,
                                                 @RequestParam(required = false) String siteId,
                                                 @RequestParam(required = false) StatutContrat statut,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "50") int size) {
        return service.lister(q, clientId, siteId, statut, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireContratClient")
    public ContratClientDto parId(@PathVariable String id) {
        return service.parId(id);
    }

    @PostMapping
    @Operation(operationId = "creerContratClient")
    public ResponseEntity<ContratClientDto> creer(@RequestBody ContratClientDto dto) {
        return ResponseEntity.status(201).body(service.creer(dto));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "modifierContratClient")
    public ContratClientDto modifier(@PathVariable String id, @RequestBody ContratClientDto dto) {
        return service.modifier(id, dto);
    }

    @PostMapping("/{id}/valider")
    @PreAuthorize("@droits.peut('commercial.contrats', 'VALIDATION')")
    @Operation(operationId = "validerContratClient")
    public ContratClientDto valider(@PathVariable String id) {
        return service.valider(id);
    }

    @PostMapping("/{id}/terminer")
    @PreAuthorize("@droits.peut('commercial.contrats', 'VALIDATION')")
    @Operation(operationId = "terminerContratClient")
    public ContratClientDto terminer(@PathVariable String id, @RequestBody(required = false) FinContratPayload corps) {
        return service.terminer(id, corps == null ? null : corps.dateFin(), corps == null ? null : corps.motif());
    }

    @PostMapping("/{id}/annuler")
    @PreAuthorize("@droits.peut('commercial.contrats', 'VALIDATION')")
    @Operation(operationId = "annulerContratClient")
    public ContratClientDto annuler(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.annuler(id, corps == null ? null : corps.getMotif());
    }

    @PostMapping("/{id}/abandonner")
    @Operation(operationId = "abandonnerContratClient")
    public ContratClientDto abandonner(@PathVariable String id) {
        return service.abandonner(id);
    }
}
