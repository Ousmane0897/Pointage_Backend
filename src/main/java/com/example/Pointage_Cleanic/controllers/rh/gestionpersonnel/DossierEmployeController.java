package com.example.Pointage_Cleanic.controllers.rh.gestionpersonnel;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.security.DroitsExpr;

import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeBulkImportRequest;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeBulkImportResponse;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeDto;
import com.example.Pointage_Cleanic.Dto.referentiels.IdentiteEmployeDto;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeStatutRequest;
import com.example.Pointage_Cleanic.Enum.StrategieErreursImport;
import com.example.Pointage_Cleanic.services.rh.DossierEmployeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@PreAuthorize("@droits.peut('rh.dossierEmploye')")
@Tag(name = "gestion-personnel")
@RestController
@RequestMapping("/api/gestion-personnel/employes")
@RequiredArgsConstructor
public class DossierEmployeController {

    private final DossierEmployeService service;
    private final ObjectMapper objectMapper;
    private final Droits droits;
    private final java.time.Clock clock;

    /**
     * Sans {@code rh.dossierEmploye}, un lecteur du référentiel ne reçoit que la projection d'identité
     * ({@link IdentiteEmployeDto}, lot 1 / 1d), coordonnées masquées par la règle fixe. Les autres
     * modules lisent désormais {@code /api/referentiels/employes} ; cette route reste ouverte en
     * lecture pour les écrans RH des sous-modules (congés, absences…) sans {@code rh.dossierEmploye}.
     */
    private boolean vueComplete() {
        return droits.peut("rh.dossierEmploye");
    }

    @PreAuthorize(DroitsExpr.REFERENTIEL)
    @Operation(operationId = "listDossierEmploye")
    @GetMapping
    public ResponseEntity<Page<?>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String departement,
            @RequestParam(required = false) String site,
            @RequestParam(required = false) String poste,
            @RequestParam(required = false) String statut
    ) {
        Page<DossierEmployeDto> resultat = service.list(page, size, q, departement, site, poste, statut);
        return ResponseEntity.ok(vueComplete() ? resultat : resultat.map(d -> IdentiteEmployeDto.de(d, java.time.LocalDate.now(clock))));
    }

    @PreAuthorize(DroitsExpr.REFERENTIEL)
    @Operation(operationId = "getByIdDossierEmploye")
    @GetMapping("/{id}")
    public ResponseEntity<?> getById(@PathVariable String id) {
        DossierEmployeDto dossier = service.getById(id);
        return ResponseEntity.ok(vueComplete() ? dossier : IdentiteEmployeDto.de(dossier, java.time.LocalDate.now(clock)));
    }

    @Operation(operationId = "createDossierEmploye")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DossierEmployeDto> create(
            @RequestPart("dossier") String dossierJson,
            @RequestPart(value = "photo", required = false) MultipartFile photo
    ) throws IOException {
        DossierEmployeDto dto = objectMapper.readValue(dossierJson, DossierEmployeDto.class);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(dto, photo));
    }

    @Operation(operationId = "updateDossierEmploye")
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DossierEmployeDto> update(
            @PathVariable String id,
            @RequestPart("dossier") String dossierJson,
            @RequestPart(value = "photo", required = false) MultipartFile photo
    ) throws IOException {
        DossierEmployeDto dto = objectMapper.readValue(dossierJson, DossierEmployeDto.class);
        return ResponseEntity.ok(service.update(id, dto, photo));
    }

    @Operation(operationId = "deleteDossierEmploye")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "updateStatutDossierEmploye")
    @PutMapping("/{id}/statut")
    public ResponseEntity<DossierEmployeDto> updateStatut(
            @PathVariable String id,
            @RequestBody DossierEmployeStatutRequest request
    ) {
        return ResponseEntity.ok(service.updateStatut(id, request));
    }

    @PreAuthorize(DroitsExpr.REFERENTIEL)
    @Operation(operationId = "getPhotoDossierEmploye", responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "image/*",
            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    @GetMapping("/{id}/photo")
    public ResponseEntity<org.springframework.core.io.InputStreamResource> getPhoto(@PathVariable String id) {
        // 1i : type réel du contenu (toujours « image/jpeg » avant), nom neutre.
        return service.contenuPhoto(id)
                .map(c -> ReponseFichier.de(c, "photo", c.fichier() != null ? c.fichier().getMimeType()
                        : typeReel(c), false))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Octets d'avant la reprise 0055 : type reconnu par la signature, comme après la reprise. */
    private static String typeReel(com.example.Pointage_Cleanic.services.fichiers.FichierService.Contenu c) {
        try {
            // Flux en mémoire (ByteArrayInputStream) : la détection le rembobine.
            return com.example.Pointage_Cleanic.services.fichiers.DetectionType.detecter(c.flux());
        } catch (java.io.IOException e) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
    }

    /**
     * Import massif de dossiers employés. Consommé par le frontend à la place
     * d'une boucle d'appels POST /api/gestion-personnel/employes pour les imports Excel.
     * <p>
     * Le champ {@code strategieErreurs} est optionnel : s'il est absent du payload,
     * la stratégie {@code TOUT_OU_RIEN} est appliquée par défaut.
     * <p>
     * Codes HTTP :
     * <ul>
     *   <li>200 : toutes les lignes insérées.</li>
     *   <li>207 : import partiel (stratégie IMPORTER_LIGNES_VALIDES avec erreurs).</li>
     *   <li>400 : payload invalide (vide, trop grand).</li>
     *   <li>422 : stratégie TOUT_OU_RIEN avec au moins une erreur → aucune insertion.</li>
     * </ul>
     */
    @Operation(operationId = "importBulkDossierEmploye")
    @PostMapping(value = "/bulk", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DossierEmployeBulkImportResponse> importBulk(
            @RequestBody DossierEmployeBulkImportRequest request
    ) {
        String userEmail = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null) userEmail = auth.getName();

        DossierEmployeBulkImportResponse response = service.importBulk(request, userEmail);

        if (response.errors().isEmpty()) {
            return ResponseEntity.ok(response);
        }
        if (request.strategieErreurs() == StrategieErreursImport.TOUT_OU_RIEN) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(response);
        }
        return ResponseEntity.status(HttpStatus.MULTI_STATUS).body(response);
    }
}