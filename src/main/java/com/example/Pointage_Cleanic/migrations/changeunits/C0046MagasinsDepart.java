package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.MagasinsDepartMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Magasins de départ MAG-CENTRAL et MAG-ATELIER (lot 1 / 1e), voir {@link MagasinsDepartMigration}. */
@ChangeUnit(id = MagasinsDepartMigration.ID, order = "0046", author = "lot1-1e")
public class C0046MagasinsDepart {

    private final MagasinsDepartMigration migration;

    public C0046MagasinsDepart(MagasinsDepartMigration migration) {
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
