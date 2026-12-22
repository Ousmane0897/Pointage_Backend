package com.example.Pointage_Cleanic.controllers.stockv2;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.stockv2.BonSortieDto;
import com.example.Pointage_Cleanic.Dto.stockv2.BonSortiePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.DecisionPayload;
import com.example.Pointage_Cleanic.Enum.stockv2.StatutBon;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeSortie;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.services.stockv2.BonSortieService;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@PreAuthorize("@droits.peutUnParmi('stock.bonsSortie', 'stock.workflowValidation')")
@Tag(name = "stock")
@RestController
@RequestMapping("/api/stock/bons-sortie")
@RequiredArgsConstructor
public class BonSortieController {

    private final BonSortieService service;

    @Operation(operationId = "listerBonsSortie")
    @GetMapping
    public ResponseEntity<PageResponse<BonSortieDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) StatutBon statut,
            @RequestParam(required = false) TypeSortie type,
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return ResponseEntity.ok(service.list(page, size, q, statut, type, siteId, dateDebut, dateFin));
    }

    @Operation(operationId = "lireBonSortie")
    @GetMapping("/{id}")
    public ResponseEntity<BonSortieDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @Operation(operationId = "creerBonSortie")
    @PostMapping
    public ResponseEntity<BonSortieDto> creer(@RequestBody BonSortiePayload payload) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creer(payload));
    }

    @Operation(operationId = "modifierBonSortie")
    @PutMapping("/{id}")
    public ResponseEntity<BonSortieDto> modifier(@PathVariable String id, @RequestBody BonSortiePayload payload) {
        return ResponseEntity.ok(service.modifier(id, payload));
    }

    /** Abandon d'un brouillon (lot 1 / 1b, D4) : remplace l'ancien DELETE, le bon est conservé. */
    @Operation(operationId = "abandonnerBonSortie")
    @PostMapping("/{id}/abandonner")
    public BonSortieDto abandonner(@PathVariable String id) {
        return service.abandonner(id);
    }

    /**
     * Annulation d'un bon EFFECTIF (lot 1 / 1b, D4) : remplace la suppression définitive. Le bon
     * est conservé (statut ANNULE, motif tracé) et ses mouvements sont contre-passés par des
     * mouvements inverses. Super-administrateur, motif de 10 caractères minimum.
     */
    @PreAuthorize("@droits.peut('stock.bonsSortie', 'TOUT')")
    @Operation(operationId = "annulerBonSortie")
    @PostMapping("/{id}/annuler")
    public BonSortieDto annuler(@PathVariable String id, @RequestBody(required = false) MotifPayload payload) {
        return service.annuler(id, payload == null ? null : payload.getMotif());
    }

    @Operation(operationId = "soumettreBonSortie")
    @PostMapping("/{id}/soumettre")
    public ResponseEntity<BonSortieDto> soumettre(@PathVariable String id) {
        return ResponseEntity.ok(service.soumettre(id));
    }

    /**
     * Reprise d'un bon refusé : il repasse en BROUILLON pour correction, l'historique du cycle
     * refusé et le motif de refus étant conservés. 409 hors statut REFUSE, 403 hors créateur /
     * contrôleur de stock / super-administrateur.
     */
    @Operation(operationId = "reprendreBonSortie")
    @PostMapping("/{id}/reprendre")
    public ResponseEntity<BonSortieDto> reprendre(@PathVariable String id) {
        return ResponseEntity.ok(service.reprendre(id));
    }

    @PreAuthorize("@droits.peut('stock.bonsSortie', 'VALIDATION')")
    @Operation(operationId = "validerBonSortie")
    @PostMapping("/{id}/valider")
    public ResponseEntity<BonSortieDto> valider(@PathVariable String id,
                                                @RequestBody(required = false) DecisionPayload decision) {
        return ResponseEntity.ok(service.valider(id, decision));
    }

    @PreAuthorize("@droits.peut('stock.bonsSortie', 'VALIDATION')")
    @Operation(operationId = "refuserBonSortie")
    @PostMapping("/{id}/refuser")
    public ResponseEntity<BonSortieDto> refuser(@PathVariable String id,
                                                @RequestBody(required = false) DecisionPayload decision) {
        return ResponseEntity.ok(service.refuser(id, decision));
    }
}
