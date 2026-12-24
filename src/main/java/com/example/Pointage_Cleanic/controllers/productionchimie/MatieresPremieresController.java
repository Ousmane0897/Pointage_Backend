package com.example.Pointage_Cleanic.controllers.productionchimie;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.productionchimie.MatierePremiereDto;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import com.example.Pointage_Cleanic.services.productionchimie.MatierePremiereService;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

@PreAuthorize("@droits.peutUnParmi('productionChimie.*')")
@Tag(name = "production-chimie")
@RestController
@RequestMapping("/api/production-chimie/stock-chimie/matieres-premieres")
@RequiredArgsConstructor
public class MatieresPremieresController {

    private final MatierePremiereService service;
    private final ObjectMapper objectMapper;

    @GetMapping
    @Operation(operationId = "listerMatieresPremieres")
    public ResponseEntity<PageResponse<MatierePremiereDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean sousSeuilCritique,
            @RequestParam(required = false) Boolean actif
    ) {
        return ResponseEntity.ok(service.list(page, size, q, sousSeuilCritique, actif));
    }

    @GetMapping("/actives")
    @Operation(operationId = "listerMatieresPremieresActives")
    public ResponseEntity<List<MatierePremiereDto>> listActives() {
        return ResponseEntity.ok(service.listActives());
    }

    @GetMapping("/sous-seuil")
    @Operation(operationId = "listerMatieresPremieresSousSeuil")
    public ResponseEntity<List<MatierePremiereDto>> listSousSeuil() {
        return ResponseEntity.ok(service.listSousSeuil());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireMatierePremiere")
    public ResponseEntity<MatierePremiereDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "creerMatierePremiere")
    public ResponseEntity<MatierePremiereDto> create(
            @RequestPart("matiere") String matiereJson,
            @RequestPart(value = "ficheSecurite", required = false) MultipartFile ficheSecurite
    ) throws IOException {
        MatierePremiereDto dto = objectMapper.readValue(matiereJson, MatierePremiereDto.class);
        MatierePremiereDto created = service.create(dto, ficheSecurite);
        return ResponseEntity.status(201).body(created);
    }

    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres')")
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "modifierMatierePremiere")
    public ResponseEntity<MatierePremiereDto> update(
            @PathVariable String id,
            @RequestPart("matiere") String matiereJson,
            @RequestPart(value = "ficheSecurite", required = false) MultipartFile ficheSecurite,
            @RequestParam(value = "supprimerFicheSecurite", defaultValue = "false") boolean supprimerFicheSecurite
    ) throws IOException {
        MatierePremiereDto dto = objectMapper.readValue(matiereJson, MatierePremiereDto.class);
        return ResponseEntity.ok(service.update(id, dto, ficheSecurite, supprimerFicheSecurite));
    }

    /** Plus de suppression (lot 1 / 1e, D4) : désactivation motivée, même droit que l'ancien DELETE. */
    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres')")
    @PostMapping("/{id}/desactiver")
    @Operation(operationId = "desactiverMatierePremiere")
    public MatierePremiereDto desactiver(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.desactiver(id, corps == null ? null : corps.getMotif());
    }

    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres')")
    @PostMapping("/{id}/reactiver")
    @Operation(operationId = "reactiverMatierePremiere")
    public MatierePremiereDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }

    @GetMapping("/{id}/fiche-securite")
    @Operation(operationId = "ficheSecuriteMatierePremiere", responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/pdf",
            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    public ResponseEntity<org.springframework.core.io.InputStreamResource> downloadFicheSecurite(@PathVariable String id) {
        MatierePremiere mp = service.getFicheSecurite(id);
        String mime = mp.getFicheSecuriteMimeType() == null ? MediaType.APPLICATION_PDF_VALUE : mp.getFicheSecuriteMimeType();
        String nom = mp.getFicheSecuriteNom() == null ? "fiche-securite.pdf" : mp.getFicheSecuriteNom();
        return ReponseFichier.de(service.contenuFicheSecurite(mp), nom, mime, false);
    }

    /** Lot 1 / 1i (D4) : remplace {@code DELETE /{id}/fiche-securite} ; même droit, motif obligatoire. */
    @PreAuthorize("@droits.peut('productionChimie.matieresPremieres', 'SAISIE')")
    @PostMapping("/{id}/fiche-securite/retirer")
    @Operation(operationId = "retirerFicheSecuriteMatierePremiere")
    public MatierePremiereDto retirerFicheSecurite(@PathVariable String id,
                                                   @RequestBody(required = false) com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload corps) {
        return service.retirerFicheSecurite(id, corps == null ? null : corps.getMotif());
    }
}