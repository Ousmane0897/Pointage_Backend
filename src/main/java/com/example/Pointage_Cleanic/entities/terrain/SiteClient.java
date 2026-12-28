package com.example.Pointage_Cleanic.entities.terrain;

import com.example.Pointage_Cleanic.Enum.terrain.FrequencePassage;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "sites_clients")
public class SiteClient {

    @Id
    private String id;

    private String code;

    private String nom;
    /**
     * Raison sociale du client : instantané écrit par le serveur depuis la fiche client
     * ({@code clientId}, lot 1 / 1f) ; jamais prise de la requête.
     */
    private String raisonSociale;
    /** Ancienne raison sociale saisie en texte, gardée quand le site est rattaché à un client (1f). */
    private String raisonSocialeOrigine;
    private String adresse;
    private String ville;
    private String pays;

    private CoordonneesGps coordonnees;
    private Integer rayonToleranceM;

    private ContactClient contactPrincipal;
    private List<ContactClient> contactsSecondaires;

    /** Champ texte libre (note / référence), distinct du fichier joint. */
    private String cahierDesCharges;

    /** Fichier PDF du cahier des charges — stocké inline, exclu du JSON. */
    @JsonIgnore
    private byte[] cahierDesChargesFichier;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    private String cahierDesChargesFichierId;
    private String cahierDesChargesNomFichier;
    private String cahierDesChargesMimeType;

    private Double surfaceM2;
    private FrequencePassage frequencePassage;
    private String frequencePersonnalisee;
    private String specificites;

    /** Plafond optionnel du nombre d'employés rattachés au site (null = pas de plafond). */
    private Integer nombreMaxEmployes;

    private boolean actif;
    /** Motif de la dernière désactivation (un site ne se supprime pas, lot 1 / 1d). */
    private String motifDesactivation;

    /**
     * Client du site (D8, CDC §6.1). Obligatoire quand le paramètre daté
     * {@code terrain.site.clientObligatoire} est vrai (faux jusqu'au référentiel client, 1f).
     */
    private String clientId;
    /** Contrat client en cours ; exigé pour un site actif si {@code terrain.site.contratObligatoire}. */
    private String contratClientId;
    /** Superviseur du site : fiche du Personnel ({@code dossiers_employes}). */
    private String superviseurId;

    /** Verrou optimiste (D8) ; posé à 0 sur les sites existants par la ChangeUnit 0029. */
    @Version
    private Long version;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}