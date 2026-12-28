package com.example.Pointage_Cleanic.controllers.stockv2;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.stockv2.MethodeValorisationPayload;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.stockv2.PrixVentePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitBulkRequest;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitBulkResponse;
import com.example.Pointage_Cleanic.Dto.stockv2.ProduitDto;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.services.stockv2.ProduitStockService;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@PreAuthorize("@droits.peutUnParmi('stock.*')")
@Tag(name = "stock")
@RestController
@RequestMapping("/api/stock/produits")
@RequiredArgsConstructor
public class ProduitStockController {

    private final ProduitStockService service;
    private final ObjectMapper objectMapper;

    @GetMapping
    @Operation(operationId = "listerArticles")
    public ResponseEntity<PageResponse<ProduitDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String famille,
            @RequestParam(required = false) String categorieId,
            @RequestParam(required = false) String fournisseurId,
            @RequestParam(required = false) String fournisseur,
            @RequestParam(required = false) Boolean sousSeuil,
            @RequestParam(required = false) Boolean actif
    ) {
        return ResponseEntity.ok(service.list(page, size, q, famille, categorieId, fournisseurId, fournisseur, sousSeuil, actif));
    }

    @GetMapping("/actifs")
    @Operation(operationId = "listerArticlesActifs")
    public ResponseEntity<List<ProduitDto>> actifs() {
        return ResponseEntity.ok(service.listActifs());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireArticle")
    public ResponseEntity<ProduitDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PreAuthorize("@droits.peut('stock.catalogue')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "creerArticle")
    public ResponseEntity<ProduitDto> create(
            @RequestPart("produit") String produitJson,
            @RequestPart(value = "photo", required = false) MultipartFile photo,
            @RequestPart(value = "ficheTechnique", required = false) MultipartFile ficheTechnique
    ) throws IOException {
        ProduitDto dto = objectMapper.readValue(produitJson, ProduitDto.class);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(dto, photo, ficheTechnique));
    }

    @PreAuthorize("@droits.peut('stock.catalogue')")
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "modifierArticle")
    public ResponseEntity<ProduitDto> update(
            @PathVariable String id,
            @RequestPart("produit") String produitJson,
            @RequestPart(value = "photo", required = false) MultipartFile photo,
            @RequestPart(value = "ficheTechnique", required = false) MultipartFile ficheTechnique,
            @RequestParam(value = "supprimerPhoto", defaultValue = "false") boolean supprimerPhoto,
            @RequestParam(value = "supprimerFicheTechnique", defaultValue = "false") boolean supprimerFicheTechnique
    ) throws IOException {
        ProduitDto dto = objectMapper.readValue(produitJson, ProduitDto.class);
        return ResponseEntity.ok(service.update(id, dto, photo, ficheTechnique, supprimerPhoto, supprimerFicheTechnique));
    }

    /**
     * Un article ne se supprime pas (lot 1 / 1e) : il se désactive, avec un motif tracé. Même niveau
     * que l'ancienne suppression (TOUT), pour que chaque compte garde sa décision (MigrationDroitsIT).
     */
    @PreAuthorize("@droits.peut('stock.catalogue', 'TOUT')")
    @PostMapping("/{id}/desactiver")
    @Operation(operationId = "desactiverArticle")
    public ProduitDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PreAuthorize("@droits.peut('stock.catalogue', 'TOUT')")
    @PostMapping("/{id}/reactiver")
    @Operation(operationId = "reactiverArticle")
    public ProduitDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }

    // --- 7.6 Valorisation : écriture des champs financiers (hors formulaire multipart 7.3) ---

    @PreAuthorize("@droits.peut('stock.coutUnitaire')")
    @PatchMapping("/{id}/valorisation")
    @Operation(operationId = "definirMethodeValorisationArticle")
    public ResponseEntity<ProduitDto> definirMethodeValorisation(
            @PathVariable String id, @RequestBody MethodeValorisationPayload payload) {
        return ResponseEntity.ok(service.definirMethodeValorisation(id, payload.getMethodeValorisation()));
    }

    @PreAuthorize("@droits.peut('stock.coutUnitaire')")
    @PatchMapping("/{id}/prix-vente")
    @Operation(operationId = "definirPrixVenteArticle")
    public ResponseEntity<ProduitDto> definirPrixVente(
            @PathVariable String id, @RequestBody PrixVentePayload payload) {
        return ResponseEntity.ok(service.definirPrixVente(id, payload.getPrixVente()));
    }

    @GetMapping("/{id}/photo")
    @Operation(operationId = "photoArticle", responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "image/*",
            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    public ResponseEntity<org.springframework.core.io.InputStreamResource> photo(@PathVariable String id) {
        ProduitStock p = service.loadOrThrow(id);
        return ReponseFichier.de(service.contenuPhoto(p), p.getPhotoNom() == null ? "photo" : p.getPhotoNom(),
                p.getPhotoMimeType() == null ? MediaType.IMAGE_JPEG_VALUE : p.getPhotoMimeType(), false);
    }

    @GetMapping("/{id}/fiche-technique")
    @Operation(operationId = "ficheTechniqueArticle", responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/pdf",
            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    public ResponseEntity<org.springframework.core.io.InputStreamResource> ficheTechnique(@PathVariable String id) {
        ProduitStock p = service.loadOrThrow(id);
        return ReponseFichier.de(service.contenuFicheTechnique(p),
                p.getFicheTechniqueNom() == null ? "fiche-technique.pdf" : p.getFicheTechniqueNom(),
                p.getFicheTechniqueMimeType() == null ? MediaType.APPLICATION_PDF_VALUE : p.getFicheTechniqueMimeType(), false);
    }

    @PreAuthorize("@droits.peut('stock.catalogue')")
    @PostMapping("/bulk")
    @Operation(operationId = "importerArticles")
    public ResponseEntity<ProduitBulkResponse> bulk(@RequestBody ProduitBulkRequest request) {
        ProduitBulkResponse response = service.importBulk(request);
        HttpStatus status = response.getFailed() == 0 ? HttpStatus.OK : HttpStatus.UNPROCESSABLE_ENTITY;
        return ResponseEntity.status(status).body(response);
    }
}
