package com.example.Pointage_Cleanic.configurations;

import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.AuditorAware;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Auteur courant pour {@code @CreatedBy} / {@code @LastModifiedBy} (D6, mis en place en 1e avec les
 * premiers référentiels qui le portent : articles et magasins). Valeur : l'identifiant du compte
 * connecté ; vide hors requête authentifiée (migrations, tâches planifiées).
 *
 * <p>{@link CurrentUserProvider} est résolu à l'usage : il dépend de dépôts Mongo, eux-mêmes
 * construits avec l'audit.
 */
@Component
public class AuditeurCourant implements AuditorAware<String> {

    private final ObjectProvider<CurrentUserProvider> utilisateur;

    public AuditeurCourant(ObjectProvider<CurrentUserProvider> utilisateur) {
        this.utilisateur = utilisateur;
    }

    @Override
    public Optional<String> getCurrentAuditor() {
        CurrentUserProvider u = utilisateur.getIfAvailable();
        if (u == null) {
            return Optional.empty();
        }
        String email = u.currentEmail();
        if (email == null || "anonymousUser".equals(email)) {
            return Optional.empty();
        }
        return Optional.ofNullable(u.currentUserId());
    }
}
