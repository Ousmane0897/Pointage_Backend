package com.example.Pointage_Cleanic.controllers.fichiers;

import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/**
 * Réponse de flux d'un fichier (lot 1 / 1i), commune à {@code /api/fichiers} et aux routes des
 * propriétaires : type reconnu, taille, nom échappé par {@code ContentDisposition} (plus de nom
 * recopié tel quel dans l'en-tête), {@code inline} par défaut, {@code attachment} sur demande.
 */
public final class ReponseFichier {

    private ReponseFichier() {
    }

    public static ResponseEntity<InputStreamResource> de(FichierService.Contenu contenu, boolean telecharger) {
        return de(contenu, contenu.fichier().getNomOriginal(), contenu.fichier().getMimeType(), telecharger);
    }

    /** Variante des routes d'avant 1i, qui gardent leur type et leur disposition d'origine. */
    public static ResponseEntity<InputStreamResource> de(FichierService.Contenu contenu, String nom, String mimeType,
                                                         boolean telecharger) {
        ContentDisposition disposition = (telecharger ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(nom == null || nom.isBlank() ? "fichier" : nom, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mimeType == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : mimeType))
                .contentLength(contenu.fichier().getTaille())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(new InputStreamResource(contenu.flux()));
    }
}
