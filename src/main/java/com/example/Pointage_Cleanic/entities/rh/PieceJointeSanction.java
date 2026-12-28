package com.example.Pointage_Cleanic.entities.rh;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PieceJointeSanction {

    private String id;
    private String nom;
    private String url;
    private String mimeType;
    private Long taille;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateUpload;

    @JsonIgnore
    private byte[] contenu;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String fichierId;
}