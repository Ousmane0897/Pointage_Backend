package com.example.Pointage_Cleanic.entities.rh;

import com.example.Pointage_Cleanic.Enum.rh.GenreEmploye;
import com.example.Pointage_Cleanic.Enum.rh.SituationMatrimoniale;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "dossiers_employes")
public class DossierEmploye {

    @Id
    private String id;

    private String matricule;

    // Code agent à 4 chiffres = clé du pointage (le codeSecret envoyé par le
    // mobile correspond à cet agentId). Unique globalement, sparse car des
    // dossiers historiques peuvent ne pas encore le porter.
    private String agentId;

    /**
     * Date d'attribution du code {@link #agentId}. Posée serveur à la création, à l'import
     * et à chaque <b>changement</b> de code — jamais acceptée du client.
     */
    private LocalDateTime dateCreationAgentId;

    /**
     * Vrai quand {@link #dateCreationAgentId} a été reconstituée par le backfill depuis la
     * date de création du dossier (horodatage de l'ObjectId) : pour un dossier antérieur,
     * c'est la meilleure approximation disponible, pas une mesure.
     */
    private Boolean dateCreationAgentIdEstimee;

    // Identité
    private String nom;
    private String prenom;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateNaissance;

    private GenreEmploye genre;
    private String nationalite;
    private String numeroIdentification;
    private SituationMatrimoniale situationMatrimoniale;

    // Compteur historique. DÉRIVÉ de `enfants` dès que cette liste est renseignée,
    // et JAMAIS remis à null quand elle est vide : les dossiers antérieurs à la
    // saisie datée ne portent que lui, l'effacer perdrait la seule information
    // d'enfants à charge dont ils disposent.
    private Integer nombreEnfants;

    // Enfants à charge avec leur date de naissance. Remplacée intégralement à chaque
    // écriture (comme `affectations`). C'est cette liste, et non le compteur, qui
    // ouvre le droit à congé supplémentaire par enfant de moins de N ans — cf.
    // EnfantEmploye pour la raison d'être des dates.
    private List<EnfantEmploye> enfants;

    // Poste
    private String poste;
    private String departement;
    // Chaîne « source de vérité » historique des sites, dérivée de affectations
    // (noms joints par " - "). Conservée pour la rétro-compatibilité de tous
    // les consommateurs (pointage centralisé, filtres, KPI RH).
    private String siteAffecte;
    // Affectations multi-sites avec tranche horaire optionnelle. Remplacées
    // intégralement à chaque écriture ; siteAffecte en est dérivé côté serveur.
    private List<AffectationSite> affectations;

    // Entrée dans l'ENTREPRISE — à ne pas confondre avec AffectationSite.dateEntree,
    // qui est l'arrivée sur un site donné. Le champ Mongo reste « dateEntree » : le
    // renommer aurait rendu nulle la date de tous les dossiers déjà en base, alors que
    // seul le nom Java/JSON devait changer (même procédé que Produit.dateEntree).
    @Field("dateEntree")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEmbauche;

    private StatutDossierEmploye statut;
    private String superieurHierarchiqueId;
    // 1d-2 : plus de superieurHierarchiqueNom stocké ; résolu à la lecture (services/rh/NomsSuperieurs),
    // champ effacé par la migration 0038.
    private Integer dureeEssaiMois;

    /** Date de sortie (statut SORTI, lot 1 / 1g) : le compte est désactivé ce jour-là. */
    private java.time.LocalDate dateSortie;

    // Rythme de travail hebdomadaire : une des valeurs de l'enum JoursTravail
    // (LUN_VEN, LUN_SAM, LUN_DIM). Nullable — les dossiers historiques ne le
    // portent pas ; le défaut (LUN_VEN) est appliqué côté frontend, pas ici.
    private String joursTravail;

    // Contacts
    /**
     * Téléphone au format E.164 {@code +221…} (lot 1 / 1d, décision du 09/12), unique entre les
     * fiches (index {@code telephone_unique}). Normalisé à l'écriture par le service.
     */
    private String telephone;
    /**
     * Valeur d'avant 1d que la migration 0031 n'a pas pu garder dans {@link #telephone} : format non
     * reconnu, ou numéro porté par plusieurs fiches. À traiter par la RH (et avant la connexion des
     * agents par téléphone, 1m). Jamais écrit par le client.
     */
    private String telephoneOrigine;
    /** Ids des fiches legacy rapprochées de cette fiche (migration 0032, conception §3.1). */
    private List<String> idsHistoriques;
    /** Verrou optimiste (lot 1 / 1d) : posé à 0 sur l'existant par la migration 0031. */
    @org.springframework.data.annotation.Version
    private Long version;

    // Indexé (non unique) : sert de jointure entre le compte de connexion
    // — l'email est le subject du JWT — et le dossier employé, cf. CongeIdentiteService.
    private String email;
    private String adresse;

    // Urgence
    private ContactUrgence contactUrgence;

    // Photo (stockée en byte[], exposée via endpoint dédié)
    private byte[] photo;
    /** Fichier en GridFS (lot 1 / 1i, D12) ; posé, il fait foi et les octets d'avant 1i ne sont plus lus. */
    private String photoFichierId;

    // Données paie (non présentes dans le modèle TS DossierEmploye, mais
    // nécessaires au module 6.3 pour générer le bulletin — saisies côté
    // RH/paie, peuvent rester null en création initiale)
    private String categorieCode;
    private String numeroIpres;
    private String numeroCss;
    /** Lot 1 / 1f : remplace {@code rib} et {@code banque} (migration 0053). */
    private ModePaiement modePaiement;
}