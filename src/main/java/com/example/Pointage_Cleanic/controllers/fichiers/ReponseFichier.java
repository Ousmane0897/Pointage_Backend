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

    /** 404 sans corps : place vide, ou fichier retiré. */
    public static ResponseEntity<InputStreamResource> de(java.util.Optional<FichierService.Contenu> contenu, String nom,
                                                         String mimeType, boolean telecharger) {
        return contenu.map(c -> de(c, nom, mimeType, telecharger))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    public static ResponseEntity<InputStreamResource> de(FichierService.Contenu contenu, boolean telecharger) {
        return de(contenu, contenu.fichier().getNomOriginal(), contenu.fichier().getMimeType(), telecharger);
    }

    /**
     * En-tête {@code Content-Disposition}. Nom ASCII : {@code filename="…"} comme avant 1i, guillemets et
     * barres obliques inverses échappés. Sinon un repli ASCII (caractères hors ASCII et guillemets
     * remplacés par « _ ») plus {@code filename*} (RFC 5987) : le nom n'est plus recopié tel quel.
     */
    static String disposition(boolean telecharger, String nom) {
        String type = telecharger ? "attachment" : "inline";
        if (StandardCharsets.US_ASCII.newEncoder().canEncode(nom)) {
            return ContentDisposition.builder(type).filename(nom).build().toString();
        }
        StringBuilder repli = new StringBuilder();
        nom.codePoints().forEach(c -> repli.append(c < 0x20 || c > 0x7E || c == '"' || c == '\\' ? '_' : (char) c));
        StringBuilder encode = new StringBuilder();
        for (byte b : nom.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || "!#$&+-.^_`|~".indexOf(c) >= 0) {
                encode.append(c);
            } else {
                encode.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        return type + "; filename=\"" + repli + "\"; filename*=UTF-8''" + encode;
    }

    /** Variante des routes d'avant 1i, qui gardent leur type et leur disposition d'origine. */
    public static ResponseEntity<InputStreamResource> de(FichierService.Contenu contenu, String nom, String mimeType,
                                                         boolean telecharger) {
        String disposition = disposition(telecharger, nom == null || nom.isBlank() ? "fichier" : nom);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mimeType == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : mimeType))
                .contentLength(contenu.taille())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .body(new InputStreamResource(contenu.flux()));
    }
}
