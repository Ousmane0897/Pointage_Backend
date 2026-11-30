package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.PropositionsCdcMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Valeurs du CDC §13.4 en versions futures « proposées » (lot 1 / 1c), voir {@link PropositionsCdcMigration}. */
@ChangeUnit(id = PropositionsCdcMigration.ID, order = "0021", author = "lot1-1c")
public class C0021PropositionsCdc {

    private final PropositionsCdcMigration migration;

    public C0021PropositionsCdc(PropositionsCdcMigration migration) {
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
