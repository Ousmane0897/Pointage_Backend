package com.example.Pointage_Cleanic.controllers.terrain;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;

import com.example.Pointage_Cleanic.Dto.terrain.AlerteMaintenance;
import com.example.Pointage_Cleanic.Enum.terrain.StatutMateriel;
import com.example.Pointage_Cleanic.Enum.terrain.TypeMateriel;
import com.example.Pointage_Cleanic.entities.terrain.EvenementMateriel;
import com.example.Pointage_Cleanic.entities.terrain.MaintenanceProgrammee;
import com.example.Pointage_Cleanic.entities.terrain.Materiel;
import com.example.Pointage_Cleanic.services.terrain.MaterielService;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@PreAuthorize("@droits.peutUnParmi('terrain.*')")
@Tag(name = "terrain")
@RestController
@RequestMapping("/api/terrain/materiel")
@RequiredArgsConstructor
public class MaterielController {

    private final MaterielService service;

    @Operation(operationId = "listMateriel")
    @GetMapping
    public PageResponse<Materiel> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TypeMateriel type,
            @RequestParam(required = false) StatutMateriel statut,
            @RequestParam(required = false) String siteAffecteId) {
        return service.list(page, size, q, type, statut, siteAffecteId);
    }

    @Operation(operationId = "alertesMateriel")
    @GetMapping("/alertes")
    public List<AlerteMaintenance> alertes() {
        return service.alertes();
    }

    @Operation(operationId = "listMaintenancesMateriel")
    @GetMapping("/maintenance-programmee")
    public List<MaintenanceProgrammee> listMaintenances(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return service.listMaintenances(dateDebut, dateFin);
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "creerMaintenanceMateriel")
    @PostMapping("/maintenance-programmee")
    public ResponseEntity<MaintenanceProgrammee> creerMaintenance(@RequestBody MaintenanceProgrammee maintenance) {
        return ResponseEntity.status(201).body(service.creerMaintenance(maintenance));
    }

    @Operation(operationId = "getByIdMateriel")
    @GetMapping("/{id}")
    public Materiel getById(@PathVariable String id) {
        return service.getById(id);
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "createMateriel")
    @PostMapping
    public ResponseEntity<Materiel> create(@RequestBody Materiel materiel) {
        return ResponseEntity.status(201).body(service.create(materiel));
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "updateMateriel")
    @PutMapping("/{id}")
    public Materiel update(@PathVariable String id, @RequestBody Materiel materiel) {
        return service.update(id, materiel);
    }

    /** Plus de suppression (lot 1 / 1e, D4) : mise hors service motivée, même droit que l'ancien DELETE. */
    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "desactiverMateriel")
    @PostMapping("/{id}/desactiver")
    public Materiel desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "reactiverMateriel")
    @PostMapping("/{id}/reactiver")
    public Materiel reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "affecterMateriel")
    @PostMapping("/{materielId}/affecter")
    public Materiel affecter(@PathVariable String materielId, @RequestBody Map<String, String> body) {
        return service.affecter(materielId, body.get("siteId"), body.get("commentaire"));
    }

    @Operation(operationId = "historiqueMateriel")
    @GetMapping("/{materielId}/historique")
    public List<EvenementMateriel> historique(@PathVariable String materielId) {
        return service.historique(materielId);
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "panneMateriel")
    @PostMapping("/{materielId}/panne")
    public EvenementMateriel panne(@PathVariable String materielId, @RequestBody Map<String, String> body) {
        return service.panne(materielId, body.get("description"));
    }

    @PreAuthorize("@droits.peut('terrain.materiel')")
    @Operation(operationId = "maintenanceMateriel")
    @PostMapping("/{materielId}/maintenance")
    public EvenementMateriel maintenance(@PathVariable String materielId, @RequestBody EvenementMateriel evenement) {
        return service.maintenance(materielId, evenement);
    }
}