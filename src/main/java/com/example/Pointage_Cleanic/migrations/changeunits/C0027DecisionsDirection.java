package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.DecisionsDirectionMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Décisions de la Direction ajoutées après la 0024 (lot 1 / 1g, alertes Terrain escaladées, CDC §6.4), voir {@link DecisionsDirectionMigration}. */
@ChangeUnit(id = DecisionsDirectionMigration.ID, order = "0027", author = "lot1-1g")
public class C0027DecisionsDirection {

    private final DecisionsDirectionMigration migration;

    public C0027DecisionsDirection(DecisionsDirectionMigration migration) {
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
