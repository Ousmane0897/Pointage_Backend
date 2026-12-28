package com.example.Pointage_Cleanic.Enum.fichiers;

/**
 * État d'un fichier (lot 1 / 1i, D12). Un fichier n'est jamais supprimé par l'application :
 * <ul>
 *   <li>{@code ACTIF} : servi par sa route et listé avec son propriétaire ;</li>
 *   <li>{@code REMPLACE} : une nouvelle version a pris sa place (lien {@code remplacePar}) ;</li>
 *   <li>{@code RETIRE} : retiré avec un motif (erreur de dépôt, fichier sans objet), plus servi ;</li>
 *   <li>{@code ARCHIVE} : réservé à la conservation (1l, D15).</li>
 * </ul>
 */
public enum StatutFichier {
    ACTIF,
    REMPLACE,
    RETIRE,
    ARCHIVE
}
