package com.example.Pointage_Cleanic.controllers.terrain;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.access.prepost.PreAuthorize;
import com.example.Pointage_Cleanic.security.DroitsExpr;

import com.example.Pointage_Cleanic.Dto.terrain.EffectifSiteDto;
import com.example.Pointage_Cleanic.Dto.terrain.SiteClientDto;
import com.example.Pointage_Cleanic.Enum.terrain.FrequencePassage;
import com.example.Pointage_Cleanic.Enum.terrain.PerimetreEffectif;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.services.terrain.EffectifSiteService;
import com.example.Pointage_Cleanic.services.terrain.SiteClientService;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@PreAuthorize(DroitsExpr.REFERENTIEL)
@Tag(name = "terrain")
@RestController
@RequestMapping("/api/terrain/sites-clients")
@RequiredArgsConstructor
public class SitesClientsController {

    private final SiteClientService service;
    private final EffectifSiteService effectifSiteService;
    private final ObjectMapper objectMapper;

    @Operation(operationId = "listerSitesClients")
    @GetMapping
    public PageResponse<SiteClientDto> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String ville,
            @RequestParam(required = false) FrequencePassage frequencePassage,
            @RequestParam(required = false) Boolean actif) {
        return service.list(page, size, q, ville, frequencePassage, actif);
    }

    @Operation(operationId = "listerSitesClientsActifs")
    @GetMapping("/actifs")
    public List<SiteClientDto> listActifs() {
        return service.listActifs();
    }

    @Operation(operationId = "lireSiteClient")
    @GetMapping("/{id}")
    public SiteClientDto getById(@PathVariable String id) {
        return service.getById(id);
    }

    @Operation(operationId = "effectifSiteClient")
    @GetMapping("/{id}/effectif")
    public EffectifSiteDto effectif(
            @PathVariable String id,
            @RequestParam PerimetreEffectif perimetre,
            @RequestParam(required = false) String excludeEmployeId,
            @RequestParam(required = false) String excludeAffectationId) {
        return effectifSiteService.calculer(id, perimetre, excludeEmployeId, excludeAffectationId);
    }

    @PreAuthorize("@droits.peut('terrain.sitesClients')")
    @Operation(operationId = "creerSiteClient")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SiteClientDto> create(
            @RequestPart("site") String siteJson,
            @RequestPart(value = "cahierDesCharges", required = false) MultipartFile cahierDesCharges
    ) throws IOException {
        SiteClientDto dto = objectMapper.readValue(siteJson, SiteClientDto.class);
        return ResponseEntity.status(201).body(service.create(dto, cahierDesCharges));
    }

    @PreAuthorize("@droits.peut('terrain.sitesClients')")
    @Operation(operationId = "modifierSiteClient")
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SiteClientDto update(
            @PathVariable String id,
            @RequestPart("site") String siteJson,
            @RequestPart(value = "cahierDesCharges", required = false) MultipartFile cahierDesCharges
    ) throws IOException {
        SiteClientDto dto = objectMapper.readValue(siteJson, SiteClientDto.class);
        return service.update(id, dto, cahierDesCharges);
    }

    /** Un site ne se supprime pas (lot 1 / 1d) : il se désactive, avec un motif tracé. */
    @PreAuthorize("@droits.peut('terrain.sitesClients', 'SAISIE')")
    @PostMapping("/{id}/desactiver")
    @Operation(operationId = "desactiverSiteClient")
    public SiteClientDto desactiver(@PathVariable String id, @RequestBody MotifRequest corps) {
        return service.desactiver(id, corps == null ? null : corps.motif());
    }

    @PreAuthorize("@droits.peut('terrain.sitesClients', 'SAISIE')")
    @PostMapping("/{id}/reactiver")
    @Operation(operationId = "reactiverSiteClient")
    public SiteClientDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }

    public record MotifRequest(String motif) {
    }

    @Operation(operationId = "cahierChargesSiteClient", responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/pdf",
            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    @GetMapping("/{id}/cahier-charges")
    public ResponseEntity<org.springframework.core.io.InputStreamResource> cahierCharges(@PathVariable String id) {
        SiteClient site = service.getCahierCharges(id);
        String mime = site.getCahierDesChargesMimeType() == null
                ? MediaType.APPLICATION_PDF_VALUE : site.getCahierDesChargesMimeType();
        String nom = site.getCahierDesChargesNomFichier() == null
                ? "cahier-charges.pdf" : site.getCahierDesChargesNomFichier();
        return ReponseFichier.de(service.contenuCahierCharges(site), nom, mime, false);
    }
}