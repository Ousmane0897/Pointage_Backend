package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.rh.NiveauValidationConge;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Résout l'identité métier de l'appelant pour le circuit de validation des congés.
 *
 * <p>Le JWT ne porte <b>ni id ni employeId</b> : « qui suis-je » et « de qui suis-je le
 * supérieur » ne peuvent se déduire que de l'e-mail (subject du token) rapproché du dossier
 * employé. C'est la brique dont dépendent {@code /moi}, {@code /mes-demandes} et
 * {@code /a-valider}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CongeIdentiteService {

    /**
     * Validateurs RH (niveau 2) : VALIDATION sur {@code rh.conges} (avant 1g : rôle {@code RH}).
     */
    public static final String CLE_CONGES = "rh.conges";

    /**
     * Dépôt d'une demande au nom de ses <b>subordonnés directs</b> (avant 1g : rôle
     * {@code EXPLOITATION}) : SAISIE sur {@code rh.congesEquipe}.
     */
    public static final String CLE_CONGES_EQUIPE = "rh.congesEquipe";

    private final CurrentUserProvider currentUserProvider;
    private final Droits droits;
    private final DossierEmployeRepository dossierEmployeRepository;

    // ─── Identité ─────────────────────────────────────────────────────────────

    public String emailCourant() {
        return currentUserProvider.currentEmail();
    }

    public String nomCourant() {
        return currentUserProvider.currentUserNom();
    }

    public String idUtilisateurCourant() {
        return currentUserProvider.currentUserId();
    }

    /**
     * Dossier employé de l'appelant, vide si son compte n'est rattaché à aucun dossier
     * (comptes techniques, super-admin non salarié…).
     */
    public Optional<DossierEmploye> employeCourant() {
        String email = emailCourant();
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        List<DossierEmploye> trouves = dossierEmployeRepository.findByEmailIgnoreCase(email.trim());
        if (trouves.isEmpty()) {
            return Optional.empty();
        }
        if (trouves.size() > 1) {
            // `email` n'est pas contraint unique en base : on tranche de façon déterministe
            // (le plus petit id) pour ne pas dépendre de l'ordre de la collection.
            log.warn("{} dossiers employés partagent l'email {} — résolution sur le premier id.",
                    trouves.size(), email);
            return trouves.stream().min(Comparator.comparing(DossierEmploye::getId));
        }
        return Optional.of(trouves.get(0));
    }

    /** Id du dossier employé de l'appelant, ou {@code null} s'il n'est pas rattaché. */
    public String employeIdCourant() {
        return employeCourant().map(DossierEmploye::getId).orElse(null);
    }

    // ─── Rôles ────────────────────────────────────────────────────────────────

    /** Validateur RH (niveau 2) : VALIDATION sur {@code rh.conges}. */
    public boolean estRh() {
        return droits.peut(CLE_CONGES, NiveauDroit.VALIDATION);
    }

    /**
     * Direction Générale (niveau 3) : droit sensible {@code VALIDER_EN_DERNIER} (D10). Avant 1g :
     * le super-admin, qui est le compte de la Directrice (décision du 01/12).
     */
    public boolean estDirection() {
        return droits.valideEnDernier();
    }

    /** Peut déposer une demande au nom de n'importe quel employé. */
    public boolean peutCreerPourAutrui() {
        return estRh() || estDirection();
    }

    /** L'appelant encadre-t-il au moins un employé ? (validateur de niveau 1) */
    public boolean estSuperieurHierarchique() {
        String employeId = employeIdCourant();
        return employeId != null
                && dossierEmployeRepository.existsBySuperieurHierarchiqueId(employeId);
    }

    /**
     * Niveaux que l'appelant peut trancher. Le super-admin les couvre tous — il valide le
     * niveau 3 et peut débloquer les précédents.
     */
    public List<NiveauValidationConge> niveauxValidables() {
        List<NiveauValidationConge> niveaux = new ArrayList<>();
        if (estDirection()) {
            niveaux.add(NiveauValidationConge.SUPERIEUR);
            niveaux.add(NiveauValidationConge.RH);
            niveaux.add(NiveauValidationConge.DIRECTION_GENERALE);
            return niveaux;
        }
        if (estSuperieurHierarchique()) {
            niveaux.add(NiveauValidationConge.SUPERIEUR);
        }
        if (estRh()) {
            niveaux.add(NiveauValidationConge.RH);
        }
        return niveaux;
    }

    // ─── Périmètre de lecture ─────────────────────────────────────────────────

    /**
     * Périmètre de lecture des congés de l'appelant, résolu en <b>une seule passe</b>.
     *
     * <p>⚠ Perf : les droits (cache de 30 s) et {@code employeCourant()} coûtent chacun une à
     * deux lectures Mongo. On les appelle ici une fois et on fait circuler le résultat —
     * ne jamais rappeler {@code estRh()} / {@code estDirection()} depuis un stream de
     * filtrage. Règle : <b>un {@code perimetreLecture()} par méthode publique</b>.
     */
    public PerimetreConges perimetreLecture() {
        if (peutCreerPourAutrui()) {
            return PerimetreConges.tout();
        }

        String moi = employeIdCourant();
        if (moi == null) {
            return PerimetreConges.vide();
        }

        Set<String> visibles = new HashSet<>();
        visibles.add(moi);
        dossierEmployeRepository.findBySuperieurHierarchiqueId(moi)
                .forEach(subordonne -> visibles.add(subordonne.getId()));
        return new PerimetreConges(false, moi, Set.copyOf(visibles));
    }

    // ─── Périmètre de dépôt ───────────────────────────────────────────────────

    /**
     * Employés au nom desquels l'appelant peut <b>déposer</b> une demande.
     *
     * <p>⚠ Volontairement <b>plus étroit</b> que {@link #perimetreLecture()} : tout
     * encadrant <i>voit</i> les congés de ses subordonnés, mais seul le rôle
     * {@code rh.congesEquipe} (ancien rôle EXPLOITATION) peut en <i>déposer</i> pour eux. Confondre les deux
     * ouvrirait le dépôt pour autrui à n'importe quel manager, ce qui n'est pas la règle
     * métier.
     *
     * <ul>
     *   <li>validateur RH ou Direction → tous les employés ;</li>
     *   <li>SAISIE sur {@code rh.congesEquipe} → lui-même et ses subordonnés directs ;</li>
     *   <li>tout autre profil → lui-même seul ;</li>
     *   <li>compte non rattaché à un dossier employé → périmètre <b>vide</b>, jamais total.</li>
     * </ul>
     *
     * <p>⚠ Perf : même règle que {@code perimetreLecture()} — <b>un seul appel par méthode
     * publique</b>, le résultat circule en variable locale.
     */
    public PerimetreConges perimetreDepot() {
        return perimetreDepot(employeCourant().orElse(null));
    }

    /**
     * Variante qui réutilise un dossier employé déjà résolu, pour éviter la lecture Mongo
     * supplémentaire de {@link #employeCourant()} là où l'appelant le tient déjà.
     */
    public PerimetreConges perimetreDepot(DossierEmploye moi) {
        if (peutCreerPourAutrui()) {
            return PerimetreConges.tout();
        }

        if (moi == null) {
            return PerimetreConges.vide();
        }

        Set<String> autorises = new HashSet<>();
        autorises.add(moi.getId());
        if (droits.peut(CLE_CONGES_EQUIPE, NiveauDroit.SAISIE)) {
            dossierEmployeRepository.findBySuperieurHierarchiqueId(moi.getId())
                    .forEach(subordonne -> autorises.add(subordonne.getId()));
        }
        return new PerimetreConges(false, moi.getId(), Set.copyOf(autorises));
    }
}
