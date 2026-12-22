package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.E2eTiersSeed;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.context.annotation.Profile;

/**
 * Essais de bout en bout : clients, fournisseurs, contrat client, grille datée et cas à trancher des
 * tiers et des champs de paie (1f). Profil e2e seulement, base dont le nom contient « e2e » (jamais
 * en production). Base remise à zéro à chaque lancement de {@code npm run e2e}.
 */
@ChangeUnit(id = "9106-e2e-tiers", order = "9106", author = "lot1-1f")
@Profile("e2e")
public class C9106E2eTiers {

    private final E2eTiersSeed migration;

    public C9106E2eTiers(E2eTiersSeed migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Transactionnelle : en cas d'échec, la base annule tout ; rien à défaire à la main.
    }
}
