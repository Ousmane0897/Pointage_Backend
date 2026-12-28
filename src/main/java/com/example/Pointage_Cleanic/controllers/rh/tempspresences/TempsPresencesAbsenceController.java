package com.example.Pointage_Cleanic.controllers.rh.tempspresences;

import com.example.Pointage_Cleanic.controllers.fichiers.ReponseFichier;
import org.springframework.security.access.prepost.PreAuthorize;

import com.example.Pointage_Cleanic.Dto.rh.RhAbsenceDto;
import com.example.Pointage_Cleanic.services.rh.RhAbsenceService;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

/**
 * Façade RH 6.2 « Temps & Présences » — CRUD absences + pièce justificative.
 * POST/PUT en multipart (part JSON « absence » + part fichier « fichier » optionnel),
 * sur le modèle de {@code ContratController}. Réutilise {@link RhAbsenceService}.
 *
 * <p>Lecture : une des trois sous-rubriques RH (les champs de santé restent masqués sans
 * {@code rh.absences}). Écriture : {@link #ECRITURE}, SAISIE sur {@code rh.absences} seulement
 * (1g, point d'arrêt 2 du 02/12, écart 5) : qui écrit une absence voit ses données de santé, et
 * personne n'écrase un motif médical qu'il ne voit pas (CDC §14, santé visible par la RH et la
 * personne seulement).
 */
@PreAuthorize("@droits.peutUnParmi('rh.absences', 'rh.conges', 'rh.dossierEmploye')")
@RestController
@RequestMapping("/api/temps-presences/absences")
@RequiredArgsConstructor
public class TempsPresencesAbsenceController {

    /** Création, modification, suppression d'une absence et dépôt d'un justificatif. */
    static final String ECRITURE = "@droits.peut('rh.absences', 'SAISIE')";

    private final RhAbsenceService rhAbsenceService;
    private final com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles protection;
    private final ObjectMapper objectMapper;

    @GetMapping
    public ResponseEntity<PageResponse<RhAbsenceDto>> search(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String employeId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String statut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam(required = false) String departement,
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(PageResponse.from(rhAbsenceService.search(
                employeId, type, statut, dateDebut, dateFin, departement, q, page, size)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<RhAbsenceDto> getById(@PathVariable String id) {
        return ResponseEntity.ok(rhAbsenceService.getById(id));
    }

    @GetMapping("/employe/{employeId}")
    public ResponseEntity<List<RhAbsenceDto>> getByEmployeId(@PathVariable String employeId) {
        return ResponseEntity.ok(rhAbsenceService.getByEmployeId(employeId));
    }

    @PreAuthorize(ECRITURE)
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RhAbsenceDto> create(
            @RequestPart("absence") String absenceJson,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier
    ) throws IOException {
        RhAbsenceDto dto = objectMapper.readValue(absenceJson, RhAbsenceDto.class);
        RhAbsenceDto created = rhAbsenceService.create(dto);
        if (fichier != null && !fichier.isEmpty()) {
            created = rhAbsenceService.uploadJustificatif(created.getId(), fichier);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PreAuthorize(ECRITURE)
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RhAbsenceDto> update(
            @PathVariable String id,
            @RequestPart("absence") String absenceJson,
            @RequestPart(value = "fichier", required = false) MultipartFile fichier
    ) throws IOException {
        RhAbsenceDto dto = objectMapper.readValue(absenceJson, RhAbsenceDto.class);
        RhAbsenceDto updated = rhAbsenceService.update(id, dto);
        if (fichier != null && !fichier.isEmpty()) {
            updated = rhAbsenceService.uploadJustificatif(id, fichier);
        }
        return ResponseEntity.ok(updated);
    }

    @PreAuthorize(ECRITURE)
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        rhAbsenceService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize(ECRITURE)
    @PostMapping(value = "/{id}/justificatif", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RhAbsenceDto> uploadJustificatif(
            @PathVariable String id,
            @RequestPart("fichier") MultipartFile fichier
    ) throws IOException {
        return ResponseEntity.ok(rhAbsenceService.uploadJustificatif(id, fichier));
    }

    @GetMapping("/{id}/justificatif")
    @io.swagger.v3.oas.annotations.Operation(operationId = "justificatifAbsence",
            responses = @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/octet-stream",
                            schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))))
    public ResponseEntity<org.springframework.core.io.InputStreamResource> downloadJustificatif(@PathVariable String id) {
        RhAbsenceDto dto = rhAbsenceService.getById(id);
        // Donnée de santé (CDC §14, lot 1 / 1g) : la RH (rh.absences) et la personne concernée seulement.
        protection.exiger(dto, com.example.Pointage_Cleanic.Enum.comptes.DroitSensible.SANTE, "pieceJustificative");
        String mimeType = dto.getPieceJustificative() != null
                && dto.getPieceJustificative().getMimeType() != null
                ? dto.getPieceJustificative().getMimeType() : "application/octet-stream";
        String nom = dto.getPieceJustificative() != null
                && dto.getPieceJustificative().getNom() != null
                ? dto.getPieceJustificative().getNom() : "justificatif";
        return ReponseFichier.de(rhAbsenceService.contenuJustificatif(id), nom, mimeType, false);
    }
}
