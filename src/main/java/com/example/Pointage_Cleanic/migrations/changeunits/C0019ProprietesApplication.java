package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ProprietesApplicationMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Propriétés application.yml vers les paramètres datés (lot 1 / 1c), voir {@link ProprietesApplicationMigration}. */
@ChangeUnit(id = ProprietesApplicationMigration.ID, order = "0019", author = "lot1-1c")
public class C0019ProprietesApplication {

    private final ProprietesApplicationMigration migration;

    public C0019ProprietesApplication(ProprietesApplicationMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Transactionnelle : un échec annule toutes les écritures de la migration.
    }
}
