package com.example.Pointage_Cleanic.services.fichiers;

import java.io.InputStream;

/**
 * Stockage du contenu des fichiers (lot 1 / 1i, D12). Implémentation GridFS dans la même base
 * ({@link StockageFichiersGridFs}) ; un stockage objet pourra la remplacer sans toucher aux appelants.
 *
 * <p><b>Hors transaction</b> : un dépôt écrit dans GridFS avant que la métadonnée {@code fichiers}
 * ne soit enregistrée (en transaction). Un dépôt dont la métadonnée n'a pas abouti est un orphelin,
 * retiré par le job hebdomadaire ({@code OrphelinsFichiersJob}).
 */
public interface StockageFichiers {

    /**
     * Dépose un contenu lu en flux : type reconnu par sa signature, taille et sha256 calculés au passage.
     *
     * @param tailleMax taille maximale en octets ({@code 0} : sans limite, pour la reprise) ; au-delà,
     *                  le dépôt est abandonné ({@code FichierException} {@code TROP_VOLUMINEUX})
     */
    ResultatDepot deposer(InputStream contenu, long tailleMax);

    /** Contenu d'un dépôt, en flux ; {@code ResourceNotFoundException} s'il n'existe pas. */
    InputStream lire(String stockageRef);

    /** Dépôt présent dans le stockage. */
    boolean existe(String stockageRef);

    /** Résultat d'un dépôt : référence, type reconnu par la signature, taille et empreinte du contenu. */
    record ResultatDepot(String stockageRef, String mimeType, long taille, String sha256) {
    }
}
