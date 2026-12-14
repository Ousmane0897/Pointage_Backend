package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Seul point de lecture du nom d'un compte (1d-2, catégorie C).
 * <p>
 * Un compte INTERNE ou AGENT dont l'{@code employeId} désigne une fiche du Personnel prend prénom,
 * nom, poste et matricule dans la fiche : la fiche est la seule source de l'identité, et les champs
 * du compte sont effacés par la migration {@code 0037}. Tout autre compte (EXTERNE, TECHNIQUE, à
 * relier, fiche disparue) garde ses propres champs ; {@link Compte#nomComplet()} reste le repli.
 * <p>
 * <b>Historique figé</b> : sert aux affichages vivants (liste des comptes, {@code /api/moi}, alertes)
 * et aux nouvelles écritures. Un nom déjà enregistré (journaux, pièces validées, auteurs) n'est
 * jamais recalculé. Les listes passent par {@link #fiches(Collection)} : une seule requête.
 */
@Service
@RequiredArgsConstructor
public class IdentiteComptes {

    private final DossierEmployeRepository dossierEmployeRepository;

    /** Identité affichable d'un compte. {@code nomComplet} n'est jamais vide (repli : e-mail). */
    public record Identite(String prenom, String nom, String poste, String matricule, String nomComplet) {
    }

    /** Identité d'un seul compte (au plus une lecture de fiche). */
    public Identite de(Compte compte) {
        if (!lieAUneFiche(compte)) {
            return depuisCompte(compte);
        }
        return dossierEmployeRepository.findById(compte.getEmployeId())
                .map(f -> depuisFiche(compte, f))
                .orElseGet(() -> depuisCompte(compte));
    }

    /** Fiches des comptes reliés, en une seule requête, indexées par id. */
    public Map<String, DossierEmploye> fiches(Collection<Compte> comptes) {
        var ids = comptes.stream().filter(IdentiteComptes::lieAUneFiche).map(Compte::getEmployeId)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return dossierEmployeRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(DossierEmploye::getId, Function.identity(), (a, b) -> a));
    }

    /** Identité d'un compte d'une liste, avec les fiches lues par {@link #fiches(Collection)}. */
    public Identite de(Compte compte, Map<String, DossierEmploye> fiches) {
        DossierEmploye f = lieAUneFiche(compte) ? fiches.get(compte.getEmployeId()) : null;
        return f == null ? depuisCompte(compte) : depuisFiche(compte, f);
    }

    /** INTERNE ou AGENT avec un {@code employeId} : le nom vient de la fiche (si elle existe). */
    public static boolean lieAUneFiche(Compte compte) {
        return compte != null
                && (compte.getType() == TypeCompte.INTERNE || compte.getType() == TypeCompte.AGENT)
                && compte.getEmployeId() != null && !compte.getEmployeId().isBlank();
    }

    private static Identite depuisFiche(Compte compte, DossierEmploye f) {
        String complet = ((f.getPrenom() == null ? "" : f.getPrenom().trim()) + " "
                + (f.getNom() == null ? "" : f.getNom().trim())).trim();
        return new Identite(f.getPrenom(), f.getNom(), f.getPoste(), f.getMatricule(),
                complet.isBlank() ? Objects.requireNonNullElse(compte.email(), "") : complet);
    }

    private static Identite depuisCompte(Compte compte) {
        return new Identite(compte.getPrenom(), compte.getNom(), compte.getPoste(), null, compte.nomComplet());
    }
}
