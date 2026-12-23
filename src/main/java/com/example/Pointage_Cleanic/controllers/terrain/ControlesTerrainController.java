package com.example.Pointage_Cleanic.controllers.terrain;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.terrain.ControleQualiteTerrainDto;
import com.example.Pointage_Cleanic.Dto.terrain.EvolutionNotePoint;
import com.example.Pointage_Cleanic.Dto.terrain.GrilleEvaluationTerrainDto;
import com.example.Pointage_Cleanic.Enum.terrain.DecisionControleTerrain;
import com.example.Pointage_Cleanic.entities.terrain.PhotoControleFichier;
import com.example.Pointage_Cleanic.services.terrain.ControleQualiteService;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

@PreAuthorize("@droits.peutUnParmi('terrain.*')")
@Tag(name = "terrain")
@RestController
@RequestMapping("/api/terrain/controles-terrain")
@RequiredArgsConstructor
public class ControlesTerrainController {

    private final ControleQualiteService service;
    private final ObjectMapper objectMapper;

    // ───────────────────────── Grilles ─────────────────────────

    @Operation(operationId = "listGrillesControleTerrain")
    @GetMapping("/grilles")
    public List<GrilleEvaluationTerrainDto> listGrilles() {
        return service.listGrilles();
    }

    @Operation(operationId = "pourSiteControleTerrain")
    @GetMapping("/grilles/pour-site/{siteId}")
    public ResponseEntity<GrilleEvaluationTerrainDto> pourSite(@PathVariable String siteId) {
        return ResponseEntity.ok(service.pourSite(siteId));
    }

    @Operation(operationId = "getGrilleControleTerrain")
    @GetMapping("/grilles/{id}")
    public GrilleEvaluationTerrainDto getGrille(@PathVariable String id) {
        return service.getGrille(id);
    }

    @PreAuthorize("@droits.peut('terrain.controleQualite')")
    @Operation(operationId = "createGrilleControleTerrain")
    @PostMapping("/grilles")
    public ResponseEntity<GrilleEvaluationTerrainDto> createGrille(@Valid @RequestBody GrilleEvaluationTerrainDto dto) {
        return ResponseEntity.status(201).body(service.createGrille(dto));
    }

    @PreAuthorize("@droits.peut('terrain.controleQualite')")
    @Operation(operationId = "updateGrilleControleTerrain")
    @PutMapping("/grilles/{id}")
    public GrilleEvaluationTerrainDto updateGrille(@PathVariable String id,
                                                   @RequestBody GrilleEvaluationTerrainDto dto) {
        return service.updateGrille(id, dto);
    }

    @PreAuthorize("@droits.peut('terrain.controleQualite')")
    @Operation(operationId = "deleteGrilleControleTerrain")
    @DeleteMapping("/grilles/{id}")
    public ResponseEntity<Void> deleteGrille(@PathVariable String id) {
        service.deleteGrille(id);
        return ResponseEntity.noContent().build();
    }

    // ───────────────────────── Contrôles ─────────────────────────

    @Operation(operationId = "listControleTerrain")
    @GetMapping
    public PageResponse<ControleQualiteTerrainDto> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) DecisionControleTerrain decision,
            @RequestParam(required = false) String controleurEmployeId) {
        return service.list(page, size, dateDebut, dateFin, decision, controleurEmployeId, siteId);
    }

    @Operation(operationId = "historiqueControleTerrain")
    @GetMapping("/historique/{siteId}")
    public List<EvolutionNotePoint> historique(@PathVariable String siteId,
                                               @RequestParam(defaultValue = "12") int nbPoints) {
        return service.historique(siteId, nbPoints);
    }

    @Operation(operationId = "getControleControleTerrain")
    @GetMapping("/{id}")
    public ControleQualiteTerrainDto getControle(@PathVariable String id) {
        return service.getControle(id);
    }

    @PreAuthorize("@droits.peut('terrain.controleQualite')")
    @Operation(operationId = "createControleTerrain")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ControleQualiteTerrainDto> create(
            @RequestPart("controle") String controleJson,
            @RequestPart(value = "photos", required = false) MultipartFile[] photos
    ) throws IOException {
        ControleQualiteTerrainDto dto = objectMapper.readValue(controleJson, ControleQualiteTerrainDto.class);
        return ResponseEntity.status(201).body(service.create(dto, photos));
    }

    @Operation(operationId = "photoControleTerrain", responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "image/*",
            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    @GetMapping("/{id}/photos/{index}")
    public ResponseEntity<org.springframework.core.io.InputStreamResource> photo(@PathVariable String id, @PathVariable int index) {
        PhotoControleFichier photo = service.getPhoto(id, index);
        String mime = photo.getMimeType() == null ? MediaType.IMAGE_JPEG_VALUE : photo.getMimeType();
        String nom = photo.getNomFichier() == null ? "photo-" + index : photo.getNomFichier();
        return ReponseFichier.de(service.contenuPhoto(photo), nom, mime, false);
    }
}