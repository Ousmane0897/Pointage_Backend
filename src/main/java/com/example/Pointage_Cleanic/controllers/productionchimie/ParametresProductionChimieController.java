package com.example.Pointage_Cleanic.controllers.productionchimie;

import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.productionchimie.ParametresProductionChimieDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.productionchimie.ParametresProductionChimieService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.RequestParam;
import java.time.LocalDate;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Paramétrage global du module Production Chimie (tolérance de contrôle du total, etc.). */
@PreAuthorize("@droits.peutUnParmi('productionChimie.*')")
@RestController
@RequestMapping("/api/production-chimie/parametres")
@RequiredArgsConstructor
public class ParametresProductionChimieController {

    private final ParametresProductionChimieService service;

    /** Paramètres en vigueur à {@code date} (aujourd'hui par défaut), avec la prochaine date programmée. */
    @GetMapping
    public ResponseEntity<ParametresProductionChimieDto> get(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(service.getParametres(date));
    }

    /**
     * Nouvelle version datée ({@code dateEffet}, {@code motif}) : paramètres datés, lot 1 / 1c.
     * Réservée au super-admin en attendant le droit {@code parametres.seuils} (1g).
     */
    @PreAuthorize(DroitsExpr.PARAMETRES_SAISIE)
    @PutMapping
    public ResponseEntity<ParametresProductionChimieDto> update(
            @Valid @RequestBody ParametresProductionChimieDto dto) {
        return ResponseEntity.ok(service.programmer(dto));
    }
}
