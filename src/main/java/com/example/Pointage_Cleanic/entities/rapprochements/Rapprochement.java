package com.example.Pointage_Cleanic.entities.rapprochements;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Cas de rapprochement en attente d'une décision humaine (lot 1 / 1d, écart 3 accepté le 09/12).
 *
 * <p>Une migration ne devine jamais : un cas non univoque part au rapport ({@code migration_rapports})
 * <b>et</b> ici, d'où l'écran de rapprochement le reprend. Le démarrage n'est pas refusé. Clé
 * logique : {@code (nature, collectionObjet, objetId)} ; un cas {@code TRAITE} n'est jamais rouvert
 * par une migration rejouée.
 *
 * <p>Ne contient que des identifiants techniques et des motifs : l'écran relit l'identité dans les
 * fiches, avec le masquage du compte qui consulte.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "rapprochements")
public class Rapprochement {

    @Id
    private String id;

    private NatureRapprochement nature;
    /** Collection de l'objet à rapprocher ({@code comptes}, {@code archive_employes_complet}…). */
    private String collectionObjet;
    private String objetId;
    /** Migration qui a signalé le cas en dernier. */
    private String migrationId;
    /** Motif du rejet (ex. {@code AUCUNE_FICHE}, {@code FICHES_MULTIPLES}, {@code TELEPHONE_EN_DOUBLE}). */
    private String motif;
    /** Fiches (ou sites) candidates, par identifiant. */
    @Builder.Default
    private List<String> candidatsIds = new ArrayList<>();

    private StatutRapprochement statut;
    private Decision decision;

    private Instant creeLe;
    private Instant majLe;

    @Version
    private Long version;

    /** Décision prise à l'écran (ou reprise du fichier de décisions). */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Decision {
        /** {@code LIER}, {@code CREER}, {@code IGNORER}, {@code EXTERNE}, {@code TECHNIQUE}, {@code DISTINCTS}… */
        private String action;
        private String cibleId;
        private String motif;
        private String auteurCompteId;
        private String auteurNom;
        private Instant le;
    }
}
