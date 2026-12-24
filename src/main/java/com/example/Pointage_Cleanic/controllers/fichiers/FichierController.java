package com.example.Pointage_Cleanic.controllers.fichiers;

import com.example.Pointage_Cleanic.Dto.fichiers.FichierDto;
import com.example.Pointage_Cleanic.Dto.stockv2.MotifPayload;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Fichiers et pièces jointes (lot 1 / 1i, D12). Le droit se déduit du <b>propriétaire</b> du fichier
 * ({@code ControleAccesFichier}) : la route exige un compte connecté, le service tranche (403 sans le
 * droit sur le propriétaire, 404 hors périmètre). Pas de suppression : une pièce se remplace ou se retire.
 */
@RestController
@RequestMapping("/api/fichiers")
@RequiredArgsConstructor
@Tag(name = "fichiers")
@PreAuthorize("@droits.connecte()")
public class FichierController {

    private final FichierService service;

    @GetMapping
    @Operation(operationId = "listerFichiers")
    public List<FichierDto> lister(@RequestParam TypeProprietaireFichier proprietaireType,
                                   @RequestParam String proprietaireId,
                                   @RequestParam(defaultValue = "false") boolean historique) {
        return service.lister(proprietaireType, proprietaireId, historique);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireFichier", responses = @ApiResponse(responseCode = "200",
            content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    public ResponseEntity<InputStreamResource> lire(@PathVariable String id,
                                                    @RequestParam(defaultValue = "false") boolean telecharger) {
        return ReponseFichier.de(service.lire(id), telecharger);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "deposerFichier")
    public ResponseEntity<FichierDto> deposer(@RequestParam TypeProprietaireFichier proprietaireType,
                                              @RequestParam String proprietaireId,
                                              @RequestParam CategorieFichier categorie,
                                              @RequestPart("fichier") MultipartFile fichier) {
        return ResponseEntity.status(201).body(service.deposer(proprietaireType, proprietaireId, categorie, fichier));
    }

    @PostMapping(value = "/{id}/remplacer", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "remplacerFichier")
    public FichierDto remplacer(@PathVariable String id, @RequestPart("fichier") MultipartFile fichier) {
        return service.remplacer(id, fichier);
    }

    /** Niveau SAISIE sur le module du propriétaire, vérifié par le registre {@code ControleAccesFichier}. */
    @PreAuthorize("@droits.verifieParLeService('SAISIE')")
    @PostMapping("/{id}/retirer")
    @Operation(operationId = "retirerFichier")
    public FichierDto retirer(@PathVariable String id, @RequestBody(required = false) MotifPayload corps) {
        return service.retirer(id, corps == null ? null : corps.getMotif());
    }
}
