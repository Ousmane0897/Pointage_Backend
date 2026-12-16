package com.example.Pointage_Cleanic.entities.terrain;

import com.example.Pointage_Cleanic.Enum.terrain.StatutMateriel;
import com.example.Pointage_Cleanic.Enum.terrain.TypeMateriel;
import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.Sensible;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Unité du parc matériel (Terrain), rattachée à un article du catalogue unique de famille MATERIEL
 * (lot 1 / 1e, D8, Q12). {@code articleId} est obligatoire à la création ; une unité ancienne sans
 * article reste utilisable (affecter, panne, maintenance) mais sa fiche ne se modifie plus
 * (422 {@code ARTICLE_REQUIS}) tant que son groupe n'est pas tranché (migration 0045, écart E1).
 * Plus de suppression : mise hors service motivée ({@code /desactiver}).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "terrain_materiel")
public class Materiel {

    @Id
    private String id;

    private String code;

    /** Article du catalogue unique, famille MATERIEL (lot 1 / 1e). */
    private String articleId;

    private String nom;
    private TypeMateriel type;
    private String marque;
    private String modele;
    private String numeroSerie;

    private LocalDate dateAcquisition;
    @Sensible(DroitSensible.PRIX_ACHAT)
    private Long prixAcquisition;

    private String siteAffecteId;
    private String siteAffecteNom;

    private StatutMateriel statut;
    /** Motif de la dernière mise hors service (plus de suppression, D4). */
    private String motifDesactivation;

    private Integer intervalleMaintenanceJours;
    private LocalDate derniereMaintenance;
    private LocalDate prochaineMaintenance;

    private String observations;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}