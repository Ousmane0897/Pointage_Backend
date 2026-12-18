package com.example.Pointage_Cleanic.entities.commercial;

import com.example.Pointage_Cleanic.Enum.commercial.StatutClient;
import com.example.Pointage_Cleanic.entities.tiers.ContactTiers;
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
import java.util.ArrayList;
import java.util.List;

/**
 * Client (lot 1 / 1f, D8, CDC §3 et §9.1) : référentiel tenu par le Commercial, lu par les autres
 * modules par identifiant ({@code ReferentielClientLecture}). Fiche minimale du lot 1 ; le suivi des
 * prospects (étapes, visites, activités) vient avec le module Commercial.
 *
 * <p>Code attribué par le serveur ({@code CLI-0001}), jamais modifié. NINEA unique quand il est
 * renseigné ; raison sociale normalisée unique (rattachement des textes repris, conception §3.4).
 * Plus de suppression : désactivation motivée, refusée si le client est encore utilisé (409
 * {@code TIERS_UTILISE}).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = Client.COLLECTION)
public class Client {

    public static final String COLLECTION = "clients";

    @Id
    private String id;

    @Version
    private Long version;

    private String code;
    private String raisonSociale;
    /** Raison sociale normalisée ({@code Normalisation.texte}), écrite par le serveur. */
    private String raisonSocialeNormalisee;
    private String secteur;
    /** Identifiant fiscal (NINEA), normalisé : lettres et chiffres en majuscules, sans espace. */
    private String ninea;
    private String registreCommerce;
    private String adresse;
    private String ville;
    @Builder.Default
    private List<ContactTiers> contacts = new ArrayList<>();
    private StatutClient statut;

    /** Textes d'origine rattachés à cette fiche par la reprise (0049), normalisés. */
    @Builder.Default
    private List<String> valeursReprises = new ArrayList<>();

    private boolean actif;
    private String motifDesactivation;
    /** Fiche reprise fusionnée dans une autre (reprise 1f, cas {@code TIERS_PROCHE} tranché par LIER). */
    private String fusionneeDans;
    private String remarque;

    @CreatedBy
    private String creePar;
    @LastModifiedBy
    private String modifiePar;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
