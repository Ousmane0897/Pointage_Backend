package com.example.Pointage_Cleanic.services.fichiers;

import java.util.Base64;

/**
 * Data URL d'avant 1i ({@code data:image/png;base64,...}) : signature du client d'une intervention,
 * reprise par la migration 0055 et copiée au premier accès (lot 1 / 1i).
 */
public final class DataUrl {

    private DataUrl() {
    }

    /** Type annoncé par la data URL, ou {@code null}. */
    public static String type(String dataUrl) {
        int virgule = dataUrl == null ? -1 : dataUrl.indexOf(',');
        return dataUrl != null && dataUrl.startsWith("data:") && virgule > 5 ? dataUrl.substring(5, virgule).split(";")[0] : null;
    }

    /** Octets d'une data URL ; {@code null} si vide ou illisible. */
    public static byte[] decoder(String dataUrl) {
        if (dataUrl == null || dataUrl.isBlank()) {
            return null;
        }
        int virgule = dataUrl.indexOf(',');
        try {
            byte[] octets = Base64.getDecoder().decode(virgule >= 0 ? dataUrl.substring(virgule + 1).strip() : dataUrl.strip());
            return octets.length == 0 ? null : octets;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
