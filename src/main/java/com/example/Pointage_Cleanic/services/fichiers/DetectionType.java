package com.example.Pointage_Cleanic.services.fichiers;

import org.apache.tika.Tika;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * Type d'un contenu reconnu par sa signature (lot 1 / 1i, D12, décision du 22/12 : {@code tika-core}),
 * jamais par l'extension ni par le type annoncé. Un contenu non reconnu vaut
 * {@code application/octet-stream}.
 */
public final class DetectionType {

    public static final String INCONNU = "application/octet-stream";

    /** Types annoncés tenus pour égaux au type reconnu (reprise 0055 : pas de cas {@code TYPE_DIVERGENT}). */
    private static final Map<String, String> EQUIVALENTS = Map.of(
            "image/jpg", "image/jpeg",
            "image/pjpeg", "image/jpeg",
            "image/x-png", "image/png",
            "application/x-pdf", "application/pdf");

    private static final Tika TIKA = new Tika();

    private DetectionType() {
    }

    /**
     * Type du contenu. Le flux doit accepter {@code mark/reset} ({@code BufferedInputStream}) : seuls
     * ses premiers octets sont lus, puis il est rembobiné.
     */
    public static String detecter(InputStream flux) throws IOException {
        if (!flux.markSupported()) {
            throw new IllegalArgumentException("Le flux doit accepter mark/reset");
        }
        String type = TIKA.detect(flux);
        return type == null || type.isBlank() ? INCONNU : type;
    }

    public static String detecter(byte[] contenu) {
        String type = TIKA.detect(contenu);
        return type == null || type.isBlank() ? INCONNU : type;
    }

    /** Type annoncé rapporté à son équivalent reconnu ({@code image/jpg} → {@code image/jpeg}), en minuscules. */
    public static String normaliser(String annonce) {
        if (annonce == null || annonce.isBlank()) {
            return null;
        }
        String t = annonce.trim().toLowerCase(java.util.Locale.ROOT);
        int pointVirgule = t.indexOf(';');
        if (pointVirgule >= 0) {
            t = t.substring(0, pointVirgule).trim();
        }
        return EQUIVALENTS.getOrDefault(t, t);
    }
}
