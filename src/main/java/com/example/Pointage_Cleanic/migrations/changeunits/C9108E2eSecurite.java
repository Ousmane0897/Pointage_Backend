package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.E2eSecuriteSeed;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.context.annotation.Profile;

/**
 * Essais de bout en bout : numéros de sécurité, comptes du second facteur et limites d'envoi (1k).
 * Profil e2e seulement, base dont le nom se termine par « _e2e » (jamais en production). Base
 * remise à zéro à chaque lancement de {@code npm run e2e}.
 */
@ChangeUnit(id = "9108-e2e-securite", order = "9108", author = "lot1-1k")
@Profile("e2e")
public class C9108E2eSecurite {

    private final E2eSecuriteSeed migration;

    public C9108E2eSecurite(E2eSecuriteSeed migration) {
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
