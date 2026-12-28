package com.example.Pointage_Cleanic.entities.rh;

import com.example.Pointage_Cleanic.Enum.rh.StatutContrat;
import com.example.Pointage_Cleanic.Enum.rh.TypeContratRh;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "contrats")
public class Contrat {

    @Id
    private String id;

    private String employeId;

    private String employeNom;
    private String employePrenom;

    private TypeContratRh typeContrat;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateDebut;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateFin;

    private StatutContrat statut;
    private String clauses;
    private Integer joursAvantAlerte;

    private Integer dureeEssaiMois;

    @Builder.Default
    private List<Renouvellement> renouvellements = new ArrayList<>();

    @Builder.Default
    private List<Avenant> avenants = new ArrayList<>();

    // Fichier PDF du contrat (optionnel, stocké directement en Mongo)
    private byte[] fichierContrat;
    private String fichierContratNom;
    private String fichierContratMimeType;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    private String fichierContratFichierId;
}