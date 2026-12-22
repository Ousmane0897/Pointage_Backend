package com.example.Pointage_Cleanic.controllers.productionchimie;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.productionchimie.AjustementMpPayload;
import com.example.Pointage_Cleanic.Dto.productionchimie.MouvementStockChimieDto;
import com.example.Pointage_Cleanic.Dto.productionchimie.ReceptionMpPayload;
import com.example.Pointage_Cleanic.Enum.TypeMouvementChimie;
import com.example.Pointage_Cleanic.services.productionchimie.MouvementStockChimieService;
import com.example.Pointage_Cleanic.util.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@PreAuthorize("@droits.peutUnParmi('productionChimie.*')")
@Tag(name = "production-chimie")
@RestController
@RequestMapping("/api/production-chimie/stock-chimie/mouvements")
@RequiredArgsConstructor
public class MouvementsStockChimieController {

    private final MouvementStockChimieService service;

    @Operation(operationId = "listerMouvementsChimie")
    @GetMapping
    public ResponseEntity<PageResponse<MouvementStockChimieDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String matierePremiereId,
            @RequestParam(required = false) TypeMouvementChimie type,
            @RequestParam(required = false) String ordreFabricationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin
    ) {
        return ResponseEntity.ok(service.list(page, size, matierePremiereId, type, ordreFabricationId, dateDebut, dateFin));
    }

    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres')")
    @Operation(operationId = "receptionMatierePremiere")
    @PostMapping("/reception")
    public ResponseEntity<MouvementStockChimieDto> reception(@Valid @RequestBody ReceptionMpPayload payload) {
        return ResponseEntity.status(201).body(service.createReception(payload));
    }

    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres')")
    @Operation(operationId = "ajustementMatierePremiere")
    @PostMapping("/ajustement")
    public ResponseEntity<MouvementStockChimieDto> ajustement(@Valid @RequestBody AjustementMpPayload payload) {
        return ResponseEntity.status(201).body(service.createAjustement(payload));
    }
}