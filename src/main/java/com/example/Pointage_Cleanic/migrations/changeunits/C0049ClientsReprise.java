package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ClientsRepriseMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Reprise des clients en texte (lot 1 / 1f), voir {@link ClientsRepriseMigration}. */
@ChangeUnit(id = ClientsRepriseMigration.ID, order = "0049", author = "lot1-1f")
public class C0049ClientsReprise {

    private final ClientsRepriseMigration migration;

    public C0049ClientsReprise(ClientsRepriseMigration migration) {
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
