package com.example.Pointage_Cleanic.Dto.fichiers;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Fichier tel que le voit un écran (lot 1 / 1i) : métadonnée seule, le contenu se lit par {@code url}
 * (jeton exigé). Noms des auteurs résolus par le serveur, en une requête pour une liste.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FichierDto {
    private String id;
    private String nomOriginal;
    private String mimeType;
    private long taille;
    private CategorieFichier categorie;
    private StatutFichier statut;
    private TypeProprietaireFichier proprietaireType;
    private String proprietaireId;
    private Instant creeLe;
    private String creeParNom;
    private String remplace;
    private String remplacePar;
    private String motifRetrait;
    private Instant retireLe;
    private String retireParNom;
    /** Catégorie libre : se remplace et se retire depuis la liste des pièces jointes. */
    private boolean libre;
    /** Contenu : {@code GET /api/fichiers/{id}}. */
    private String url;
}
