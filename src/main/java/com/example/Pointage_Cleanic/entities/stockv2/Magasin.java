package com.example.Pointage_Cleanic.entities.stockv2;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Magasin (lot 1 / 1e, D8, Q5) : lieu où le stock est tenu. Type pris dans la liste de choix
 * {@code stock.typesMagasin} (CENTRAL, ATELIER, DEPORTE) ; un magasin DEPORTE est sur un site
 * client ({@code siteId} obligatoire), les autres n'en ont pas. Départ : {@code MAG-CENTRAL} et
 * {@code MAG-ATELIER} (ChangeUnit 0046). Les soldes restent par site jusqu'au lot 3 (bascule sur
 * {@code magasinId}). Plus de suppression : désactivation motivée.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = Magasin.COLLECTION)
public class Magasin {

    public static final String COLLECTION = "magasins";

    @Id
    private String id;

    @Version
    private Long version;

    private String code;
    private String libelle;
    /** Code d'un élément de {@code stock.typesMagasin}. */
    private String type;
    /** Site client du magasin déporté ; vide pour les autres types. */
    private String siteId;

    private boolean actif;
    private String motifDesactivation;
    private String remarque;

    /** Compte qui a créé, puis modifié en dernier, le magasin (D6, {@code AuditorAware}). */
    @CreatedBy
    private String creePar;
    @LastModifiedBy
    private String modifiePar;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
