package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.E2eConvergenceSeed;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.context.annotation.Profile;

/**
 * Essais de bout en bout : convergence des identités (1d-2). Profil e2e seulement, base dont le nom contient « e2e »
 * (jamais en production). Base remise à zéro à chaque lancement de {@code npm run e2e}.
 */
@ChangeUnit(id = "9104-e2e-convergence", order = "9104", author = "lot1-1d2")
@Profile("e2e")
public class C9104E2eConvergence {

    private final E2eConvergenceSeed migration;

    public C9104E2eConvergence(E2eConvergenceSeed migration) {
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
