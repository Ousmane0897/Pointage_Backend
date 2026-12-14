package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.services.comptes.IdentiteComptes;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Identité de l'utilisateur courant (issu du JWT) pour renseigner les champs d'auteur
 * ({@code resoluPar*}, {@code creePar*}, journal d'audit…).
 *
 * <p>Le JWT porte l'e-mail (subject). Depuis 1g, l'id et le nom viennent du compte
 * ({@code comptes}, mêmes identifiants que l'ancienne collection {@code utilisateur}) ; à défaut,
 * l'e-mail sert d'identifiant et de nom de repli. Le rôle n'existe plus : les décisions passent par
 * {@code Droits} et les niveaux des profils.
 */
@Component
@RequiredArgsConstructor
public class CurrentUserProvider {

    private final CompteRepository compteRepository;
    private final DossierEmployeRepository dossierEmployeRepository;
    private final IdentiteComptes identiteComptes;

    private Authentication auth() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    /** E-mail (subject) de l'utilisateur courant, ou {@code null}. */
    public String currentEmail() {
        Authentication a = auth();
        return (a == null || a.getName() == null) ? null : a.getName();
    }

    /** Compte de l'utilisateur courant. */
    public Optional<Compte> compteCourant() {
        String email = currentEmail();
        if (email == null || "anonymousUser".equals(email)) {
            return Optional.empty();
        }
        return compteRepository.findByIdentifiantsEmail(Compte.normaliserEmail(email));
    }

    /** Identifiant de l'utilisateur courant : id du compte si trouvé, sinon e-mail. */
    public String currentUserId() {
        String email = currentEmail();
        if (email == null) {
            return null;
        }
        return compteCourant().map(Compte::getId).orElse(email);
    }

    /**
     * Nom complet de l'utilisateur courant, sinon e-mail. Pour un compte relié à une fiche, le nom
     * vient de la fiche (1d-2, {@link IdentiteComptes}) ; à figer dans ce qu'on écrit, jamais à recalculer.
     */
    public String currentUserNom() {
        String email = currentEmail();
        if (email == null) {
            return null;
        }
        return compteCourant().map(c -> identiteComptes.de(c).nomComplet()).orElse(email);
    }

    /**
     * Fiche du Personnel du compte connecté (1d-2) : son {@code employeId}, s'il désigne une fiche
     * existante. Vide pour un compte EXTERNE, TECHNIQUE ou à relier.
     */
    public Optional<String> employeIdCourant() {
        return compteCourant().map(Compte::getEmployeId)
                .filter(id -> !id.isBlank())
                .filter(dossierEmployeRepository::existsById);
    }
}
