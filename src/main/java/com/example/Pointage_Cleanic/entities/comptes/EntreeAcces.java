package com.example.Pointage_Cleanic.entities.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

/**
 * Ligne du journal des accès (lot 1 / 1g, D6, CDC §13.1) : connexions, échecs, verrouillages,
 * refus, changements de droits, actions sensibles. <b>Non modifiable</b> : aucune route ni aucun
 * service ne met à jour ou ne supprime une ligne.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "journal_acces")
public class EntreeAcces {

    @Id
    private String id;

    private Instant le;
    private TypeEvenementAcces type;
    /** Identifiant saisi, masqué partiellement. */
    private String identifiantSaisi;
    /** Compte concerné (auteur de la connexion, ou cible d'un changement de droits). */
    private String compteId;
    /** Auteur d'un changement (compte connecté). */
    private String auteurId;
    private String auteurNom;
    private String motif;
    private String ip;
    private String userAgent;
    private String correlationId;
    private Map<String, Object> details;
}
