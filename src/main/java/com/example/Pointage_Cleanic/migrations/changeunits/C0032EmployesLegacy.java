package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.EmployesLegacyMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Fiches legacy rapprochées des fiches du Personnel, sans fusion (lot 1 / 1d, §3.1), voir {@link EmployesLegacyMigration}. */
@ChangeUnit(id = EmployesLegacyMigration.ID, order = "0032", author = "lot1-1d")
public class C0032EmployesLegacy {

    private final EmployesLegacyMigration migration;

    public C0032EmployesLegacy(EmployesLegacyMigration migration) {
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
