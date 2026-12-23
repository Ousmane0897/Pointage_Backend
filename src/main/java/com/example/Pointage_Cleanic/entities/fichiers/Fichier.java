package com.example.Pointage_Cleanic.entities.fichiers;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Métadonnée d'un fichier (lot 1 / 1i, D12, collection {@code fichiers}). Le contenu est dans GridFS
 * ({@code fs.files} / {@code fs.chunks}, référence {@code stockageRef}) ; il n'est jamais modifié :
 * une nouvelle version est un nouveau fichier, l'ancien passe en {@code REMPLACE}.
 *
 * <p>Type MIME, taille et sha256 sont calculés par le serveur sur le contenu ; le nom et le type
 * annoncés par le client sont gardés pour l'affichage ({@code nomOriginal}) et pour la vérification
 * ({@code mimeTypeDeclare}).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = Fichier.COLLECTION)
public class Fichier {

    public static final String COLLECTION = "fichiers";

    @Id
    private String id;

    @Version
    private Long version;

    /** Identifiant du contenu dans GridFS. */
    private String stockageRef;
    private String nomOriginal;
    /** Type reconnu par la signature du contenu. */
    private String mimeType;
    /** Type annoncé par le client ou par l'ancien document (reprise), à titre d'information. */
    private String mimeTypeDeclare;
    private long taille;
    private String sha256;

    private Proprietaire proprietaire;
    /** Champ du propriétaire qui porte ce fichier ({@code photo}, {@code ficheTechnique}, {@code photos}…). */
    private String emplacement;
    private CategorieFichier categorie;
    private StatutFichier statut;

    /** Compte qui a déposé le fichier ; nul pour une reprise (0055). */
    private String creeParCompteId;
    /** Origine : {@code SAISIE} ou {@code migration 0055-fichiers-gridfs}. */
    private String origine;
    private Instant creeLe;

    /** Fichier qui remplace celui-ci ({@code REMPLACE}). */
    private String remplacePar;
    /** Fichier remplacé par celui-ci. */
    private String remplace;

    private String motifRetrait;
    private String retireParCompteId;
    private Instant retireLe;

    /** Fin de conservation (D15) : posée par 1l, vide en 1i. */
    private LocalDate conserverJusqua;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Proprietaire {
        private TypeProprietaireFichier type;
        private String id;
    }
}
