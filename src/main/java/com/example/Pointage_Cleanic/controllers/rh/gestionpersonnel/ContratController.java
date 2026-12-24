package com.example.Pointage_Cleanic.controllers.rh.gestionpersonnel;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.*;
import com.example.Pointage_Cleanic.Dto.rh.*;
import com.example.Pointage_Cleanic.entities.rh.Avenant;
import com.example.Pointage_Cleanic.entities.rh.Contrat;
import com.example.Pointage_Cleanic.entities.rh.Renouvellement;
import com.example.Pointage_Cleanic.services.rh.ContratService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@PreAuthorize("@droits.peut('rh.contrats')")
@RestController
@RequestMapping("/api/gestion-personnel/contrats")
@RequiredArgsConstructor
public class ContratController {

    private final ContratService contratService;
    private final ObjectMapper objectMapper;

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping("/alertes")
    public ResponseEntity<List<AlerteContratDto>> getAlertesEcheance() {
        return ResponseEntity.ok(contratService.getAlertesEcheance());
    }

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping
    public ResponseEntity<Page<ContratDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String typeContrat
    ) {
        return ResponseEntity.ok(contratService.list(page, size, q, typeContrat));
    }

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping("/{id}")
    public ResponseEntity<ContratDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(contratService.getById(id));
    }

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping("/employe/{employeId}")
    public ResponseEntity<List<ContratDto>> getByEmployeId(@PathVariable String employeId) {
        return ResponseEntity.ok(contratService.getByEmployeId(employeId));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ContratDto> create(
            @RequestPart("contrat") String contratJson,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier
    ) throws IOException {
        ContratDto dto = objectMapper.readValue(contratJson, ContratDto.class);
        return ResponseEntity.status(HttpStatus.CREATED).body(contratService.create(dto, fichier));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ContratDto> update(
            @PathVariable String id,
            @RequestPart("contrat") String contratJson,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier
    ) throws IOException {
        ContratDto dto = objectMapper.readValue(contratJson, ContratDto.class);
        return ResponseEntity.ok(contratService.update(id, dto, fichier));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        contratService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping("/{id}/renouvellements")
    public ResponseEntity<List<Renouvellement>> getRenouvellements(@PathVariable String id) {
        return ResponseEntity.ok(contratService.getById(id).getRenouvellements());
    }

    @PostMapping("/{id}/renouveler")
    public ResponseEntity<ContratDto> renouveler(
            @PathVariable String id,
            @RequestBody RenouvellerContratRequest request
    ) {
        return ResponseEntity.ok(contratService.renouveler(id, request));
    }

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping("/{id}/avenants")
    public ResponseEntity<List<Avenant>> getAvenants(@PathVariable String id) {
        return ResponseEntity.ok(contratService.getById(id).getAvenants());
    }

    @PostMapping("/{id}/avenants")
    public ResponseEntity<ContratDto> ajouterAvenant(
            @PathVariable String id,
            @RequestBody AjouterAvenantRequest request
    ) {
        return ResponseEntity.ok(contratService.ajouterAvenant(id, request));
    }

    @PutMapping("/{id}/resilier")
    public ResponseEntity<ContratDto> resilier(@PathVariable String id) {
        return ResponseEntity.ok(contratService.resilier(id));
    }

    @PreAuthorize("@droits.peutUnParmi('rh.contrats', 'rh.dossierEmploye')")
    @GetMapping("/{id}/fichier")
    @io.swagger.v3.oas.annotations.Operation(operationId = "fichierContratRh",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/pdf",
                            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    public ResponseEntity<org.springframework.core.io.InputStreamResource> getFichier(@PathVariable String id) {
        Contrat contrat = contratService.getFichier(id);
        String mime = contrat.getFichierContratMimeType() != null
                ? contrat.getFichierContratMimeType() : "application/pdf";
        String nom = contrat.getFichierContratNom() != null
                ? contrat.getFichierContratNom() : "contrat.pdf";
        return ReponseFichier.de(contratService.contenuFichier(contrat), nom, mime, false);
    }

    /** Lot 1 / 1i (D4) : remplace {@code DELETE /{id}/fichier} ; même droit, motif obligatoire. */
    @PreAuthorize("@droits.peut('rh.contrats', 'SAISIE')")
    @PostMapping("/{id}/fichier/retirer")
    @io.swagger.v3.oas.annotations.Operation(operationId = "retirerFichierContratRh")
    public ResponseEntity<ContratDto> retirerFichier(@PathVariable String id,
                                                     @RequestBody(required = false) com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload corps) {
        return ResponseEntity.ok(contratService.retirerFichier(id, corps == null ? null : corps.getMotif()));
    }
}