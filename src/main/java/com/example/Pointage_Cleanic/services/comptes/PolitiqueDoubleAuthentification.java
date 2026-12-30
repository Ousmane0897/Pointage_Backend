package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.services.sms.FournisseurSms;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Quand la double authentification s'applique (lot 1 / 1k, D9, décisions du 28/12).
 *
 * <p>Elle n'est <b>exigée</b> que si trois conditions sont réunies :
 * <ol>
 *   <li>la propriété {@code securite.double-authentification.active} est vraie (variable
 *       {@code SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE}, interrupteur d'exploitation : la procédure
 *       d'urgence du prestataire la repasse à {@code false}) ;</li>
 *   <li>un profil <b>actif</b> du compte l'exige (lu à chaque connexion, pas dans le drapeau stocké) ;</li>
 *   <li>un fournisseur SMS est disponible.</li>
 * </ol>
 * Sans fournisseur réel ({@code aucun}, défaut en prod), la condition 3 est fausse : <b>la
 * Directrice n'est jamais bloquée</b> ; la connexion se fait par mot de passe et le journal des accès
 * inscrit {@code DEUXIEME_FACTEUR_INDISPONIBLE}.
 */
@Service
public class PolitiqueDoubleAuthentification {

    /** Décision pour un compte qui vient de donner un mot de passe juste. */
    public enum Decision {
        /** Aucun profil ne l'exige, ou la propriété est fausse : connexion directe. */
        NON_EXIGEE,
        /** Exigée et possible : code par SMS avant tout jeton. */
        EXIGEE,
        /** Demandée et exigée par un profil, mais aucun fournisseur SMS : connexion directe, journalisée. */
        INDISPONIBLE
    }

    private final boolean active;
    private final FournisseurSms fournisseur;
    private final ProfilRepository profilRepository;

    public PolitiqueDoubleAuthentification(@Value("${securite.double-authentification.active:false}") boolean active,
                                           FournisseurSms fournisseur, ProfilRepository profilRepository) {
        this.active = active;
        this.fournisseur = fournisseur;
        this.profilRepository = profilRepository;
    }

    /** Valeur de la propriété (l'exploitation l'a demandée). */
    public boolean demandee() {
        return active;
    }

    public boolean fournisseurDisponible() {
        return fournisseur.disponible();
    }

    /** Demandée et possible : elle s'applique aux comptes dont un profil l'exige. */
    public boolean effective() {
        return active && fournisseur.disponible();
    }

    /** Un profil actif du compte exige le second facteur. */
    public boolean exigeeParProfils(Compte compte) {
        if (compte.getProfilIds() == null || compte.getProfilIds().isEmpty()) {
            return false;
        }
        return profilRepository.findAllById(compte.getProfilIds()).stream()
                .anyMatch(p -> p.isActif() && p.isDoubleAuthentification());
    }

    public Decision pour(Compte compte) {
        if (!active || !exigeeParProfils(compte)) {
            return Decision.NON_EXIGEE;
        }
        return fournisseur.disponible() ? Decision.EXIGEE : Decision.INDISPONIBLE;
    }

    /** Pour l'état de sécurité : vrai si le profil est actif et exige le second facteur. */
    public static boolean exige(Profil p) {
        return p.isActif() && p.isDoubleAuthentification();
    }
}
