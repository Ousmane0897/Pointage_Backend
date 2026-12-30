package com.example.Pointage_Cleanic.entities.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.security.Sensible;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Compte de connexion (lot 1 / 1g, D9) : remplace les collections {@code login} et
 * {@code utilisateur}, archivées par la migration 0026.
 *
 * <ul>
 *   <li>un compte INTERNE ou AGENT part d'une fiche du Personnel ({@code employeId}) : prénom et
 *       nom en sont une copie, jamais ressaisie. Un compte migré sans fiche unique porte
 *       {@code aRelier} (rapprochement en 1d) ;</li>
 *   <li>un compte EXTERNE a une {@code dateExpiration} : il est refusé à partir du lendemain ;</li>
 *   <li>{@code perimetre} vide = tous les sites (décision du 01/12, C6) ;</li>
 *   <li>{@code desactivationProgrammeeLe} : sortie d'un employé à une date future (désactivé ce
 *       jour-là, refusé à partir de cette date) ;</li>
 *   <li>les échecs de connexion et le verrouillage vivent dans {@code tentatives_connexion}, par
 *       identifiant saisi, pour qu'un e-mail inconnu suive le même parcours.</li>
 * </ul>
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "comptes")
public class Compte {

    @Id
    private String id;

    private String employeId;
    private TypeCompte type;
    private ModeConnexion modeConnexion;

    @Builder.Default
    private Identifiants identifiants = new Identifiants();

    private String prenom;
    private String nom;
    private String poste;

    /** Hash BCrypt : jamais sérialisé, masqué dans le journal d'audit. */
    @JsonIgnore
    @ToString.Exclude
    @Sensible
    private String motDePasseHash;

    /** Code de connexion des agents (D11, 1m). */
    @JsonIgnore
    @ToString.Exclude
    @Sensible
    private String codeConnexionHash;

    /** Appareil lié (D11, 1m) : empreinte de la clé publique. */
    private Appareil appareil;

    @Builder.Default
    private List<String> profilIds = new ArrayList<>();

    @Builder.Default
    private Perimetre perimetre = new Perimetre();

    /** Dérivé des profils (au moins un profil l'exige) ; exigé en production avec 1k. */
    private boolean doubleAuthentification;

    private boolean actif;
    private String motifDesactivation;
    private LocalDate dateExpiration;
    private LocalDate desactivationProgrammeeLe;
    private boolean mustChangePassword;
    private Instant derniereConnexion;

    /** Compte migré sans fiche du Personnel unique : à relier (1d). */
    private boolean aRelier;

    private Instant creeLe;
    private String creeParId;

    @Version
    private Long version;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Identifiants {
        /** E-mail normalisé (minuscules, sans espaces). */
        private String email;
        /**
         * Téléphone E.164 : numéro du second facteur (1k, propre au compte), identifiant des agents
         * (1m). Masqué dans le journal d'audit.
         */
        @Sensible
        private String telephone;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Perimetre {
        private List<String> siteIds = new ArrayList<>();
        private List<String> magasinIds = new ArrayList<>();

        /** Périmètre vide = tous les sites (C6). */
        public boolean tousLesSites() {
            return siteIds == null || siteIds.isEmpty();
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Appareil {
        private String empreinte;
        private Instant lieLe;
    }

    public String email() {
        return identifiants == null ? null : identifiants.getEmail();
    }

    public String nomComplet() {
        String complet = ((prenom == null ? "" : prenom.trim()) + " " + (nom == null ? "" : nom.trim())).trim();
        return complet.isBlank() ? email() : complet;
    }

    public static String normaliserEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
