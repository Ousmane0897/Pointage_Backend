package com.example.Pointage_Cleanic.controllers.terrain;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.terrain.AlerteDelaiPhyto;
import com.example.Pointage_Cleanic.Enum.terrain.CategoriePhyto;
import com.example.Pointage_Cleanic.Enum.terrain.StatutApplicationPhyto;
import com.example.Pointage_Cleanic.entities.terrain.ApplicationPhyto;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.Dto.terrain.ProduitPhytoDto;
import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.services.terrain.PhytosanitaireService;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@PreAuthorize("@droits.peutUnParmi('terrain.*')")
@Tag(name = "terrain")
@RestController
@RequestMapping("/api/terrain/phytosanitaire")
@RequiredArgsConstructor
public class PhytosanitaireController {

    private final PhytosanitaireService service;

    // ───────────────────────── Produits ─────────────────────────

    @GetMapping("/produits")
    @Operation(operationId = "listerProduitsPhyto")
    public List<ProduitPhytoDto> listProduits() {
        return service.listProduits();
    }

    @GetMapping("/produits/{id}")
    @Operation(operationId = "lireProduitPhyto")
    public ProduitPhytoDto getProduit(@PathVariable String id) {
        return service.getProduit(id);
    }

    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @PostMapping("/produits")
    @Operation(operationId = "creerProduitPhyto")
    public ResponseEntity<ProduitPhytoDto> createProduit(@RequestBody ProduitPhytoDto produit) {
        return ResponseEntity.status(201).body(service.createProduit(produit));
    }

    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @PutMapping("/produits/{id}")
    @Operation(operationId = "modifierProduitPhyto")
    public ProduitPhytoDto updateProduit(@PathVariable String id, @RequestBody ProduitPhytoDto produit) {
        return service.updateProduit(id, produit);
    }

    /** Plus de suppression (lot 1 / 1e, D4) : désactivation motivée, même droit que l'ancien DELETE. */
    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @PostMapping("/produits/{id}/desactiver")
    @Operation(operationId = "desactiverProduitPhyto")
    public ProduitPhytoDto desactiverProduit(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiverProduit(id, corps == null ? null : corps.getMotif());
    }

    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @PostMapping("/produits/{id}/reactiver")
    @Operation(operationId = "reactiverProduitPhyto")
    public ProduitPhytoDto reactiverProduit(@PathVariable String id) {
        return service.reactiverProduit(id);
    }

    // ───────────────────────── Applications ─────────────────────────

    @GetMapping("/applications")
    @Operation(operationId = "listerApplicationsPhyto")
    public PageResponse<ApplicationPhyto> listApplications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String employeId,
            @RequestParam(required = false) String produitId,
            @RequestParam(required = false) CategoriePhyto categorie,
            @RequestParam(required = false) StatutApplicationPhyto statut) {
        return service.listApplications(page, size, dateDebut, dateFin, siteId, employeId, produitId, categorie, statut);
    }

    @GetMapping("/applications/periode")
    @Operation(operationId = "listerApplicationsPhytoPeriode")
    public List<ApplicationPhyto> applicationsPeriode(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return service.applicationsPeriode(dateDebut, dateFin);
    }

    @GetMapping("/applications/{id}")
    @Operation(operationId = "lireApplicationPhyto")
    public ApplicationPhyto getApplication(@PathVariable String id) {
        return service.getApplication(id);
    }

    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @PostMapping("/applications")
    @Operation(operationId = "creerApplicationPhyto")
    public ResponseEntity<ApplicationPhyto> createApplication(@RequestBody ApplicationPhyto application) {
        return ResponseEntity.status(201).body(service.createApplication(application));
    }

    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @PutMapping("/applications/{id}")
    @Operation(operationId = "modifierApplicationPhyto")
    public ApplicationPhyto updateApplication(@PathVariable String id, @RequestBody ApplicationPhyto application) {
        return service.updateApplication(id, application);
    }

    @PreAuthorize("@droits.peut('terrain.phytosanitaire')")
    @DeleteMapping("/applications/{id}")
    @Operation(operationId = "supprimerApplicationPhyto")
    public ResponseEntity<Void> deleteApplication(@PathVariable String id) {
        service.deleteApplication(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/alertes-delais")
    @Operation(operationId = "alertesDelaisPhyto")
    public List<AlerteDelaiPhyto> alertesDelais() {
        return service.alertesDelais();
    }

    @GetMapping("/registre/pdf")
    @Operation(operationId = "registrePhytoPdf")
    public ResponseEntity<byte[]> registrePdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        byte[] pdf = service.registrePdf(dateDebut, dateFin);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"registre-phyto-" + dateDebut + "_" + dateFin + ".pdf\"")
                .body(pdf);
    }
}