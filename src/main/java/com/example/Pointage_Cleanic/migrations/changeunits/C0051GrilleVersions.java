package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.GrilleVersionsMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Grille des salaires datée (lot 1 / 1f), voir {@link GrilleVersionsMigration}. */
@ChangeUnit(id = GrilleVersionsMigration.ID, order = "0051", author = "lot1-1f")
public class C0051GrilleVersions {

    private final GrilleVersionsMigration migration;

    public C0051GrilleVersions(GrilleVersionsMigration migration) {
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
