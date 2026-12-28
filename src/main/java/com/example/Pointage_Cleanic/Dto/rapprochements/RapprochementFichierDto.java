package com.example.Pointage_Cleanic.Dto.rapprochements;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;

import java.time.Instant;
import java.util.List;

/**
 * Cas « Fichiers à vérifier » (lot 1 / 1i, migration 0055) : le fichier copié, son propriétaire, le
 * motif ({@code TYPE_INCONNU}, {@code TYPE_NON_ADMIS}, {@code TYPE_DIVERGENT}, {@code TROP_VOLUMINEUX})
 * et les décisions possibles. {@code url} : aperçu par {@code GET /api/fichiers/{id}}, avec le jeton.
 * Motif {@code ECHEC_COPIE} : la copie a échoué, il n'y a pas de fichier ({@code fichierId} et
 * {@code url} nuls, aucune action) ; les octets restent servis depuis la fiche du propriétaire.
 */
public record RapprochementFichierDto(
        String id,
        String motif,
        String fichierId,
        String nomOriginal,
        String mimeType,
        String mimeTypeDeclare,
        long taille,
        CategorieFichier categorie,
        StatutFichier statutFichier,
        TypeProprietaireFichier proprietaireType,
        String proprietaireId,
        String emplacement,
        List<String> actions,
        boolean peutDecider,
        StatutRapprochement statut,
        RapprochementTiersDto.Decision decision,
        Instant creeLe,
        Long version,
        String url) {
}
