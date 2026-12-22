package com.example.Pointage_Cleanic.controllers.commercial;

import com.example.Pointage_Cleanic.Dto.commercial.ClientDto;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.Enum.commercial.StatutClient;
import com.example.Pointage_Cleanic.services.commercial.ClientService;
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
 * Clients (lot 1 / 1f, D8) : fiches tenues par le Commercial, sous {@code commercial.clients} ;
 * lecture LECTURE, écriture SAISIE, désactivation et réactivation TOUT (comme les articles).
 * Pas de suppression. Les autres modules lisent {@code /api/referentiels/clients}.
 */
@RestController
@RequestMapping("/api/commercial/clients")
@RequiredArgsConstructor
@Tag(name = "commercial")
@PreAuthorize("@droits.peut('commercial.clients')")
public class ClientController {

    private final ClientService service;

    @GetMapping
    @Operation(operationId = "listerClients")
    public PageResponse<ClientDto> lister(@RequestParam(required = false) String q,
                                          @RequestParam(required = false) StatutClient statut,
                                          @RequestParam(required = false) Boolean actif,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        return service.lister(q, statut, actif, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireClient")
    public ClientDto parId(@PathVariable String id) {
        return service.parId(id);
    }

    @PostMapping
    @Operation(operationId = "creerClient")
    public ResponseEntity<ClientDto> creer(@RequestBody ClientDto dto) {
        return ResponseEntity.status(201).body(service.creer(dto));
    }

    @PutMapping("/{id}")
    @Operation(operationId = "modifierClient")
    public ClientDto modifier(@PathVariable String id, @RequestBody ClientDto dto) {
        return service.modifier(id, dto);
    }

    @PostMapping("/{id}/desactiver")
    @PreAuthorize("@droits.peut('commercial.clients', 'TOUT')")
    @Operation(operationId = "desactiverClient")
    public ClientDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PostMapping("/{id}/reactiver")
    @PreAuthorize("@droits.peut('commercial.clients', 'TOUT')")
    @Operation(operationId = "reactiverClient")
    public ClientDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }
}
