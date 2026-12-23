package com.example.Pointage_Cleanic.entities.terrain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Signature client d'une fiche d'intervention. {@code dataUrl} = PNG base64. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SignatureClient {
    private String nom;
    private String fonction;
    private String dataUrl;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String fichierId;
    private String date;
}