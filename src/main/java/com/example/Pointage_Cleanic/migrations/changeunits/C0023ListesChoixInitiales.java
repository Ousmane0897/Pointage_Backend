package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ListesChoixInitialesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Listes de choix du lot 1 (lot 1 / 1c, D7), voir {@link ListesChoixInitialesMigration}. */
@ChangeUnit(id = ListesChoixInitialesMigration.ID, order = "0023", author = "lot1-1c")
public class C0023ListesChoixInitiales {

    private final ListesChoixInitialesMigration migration;

    public C0023ListesChoixInitiales(ListesChoixInitialesMigration migration) {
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
