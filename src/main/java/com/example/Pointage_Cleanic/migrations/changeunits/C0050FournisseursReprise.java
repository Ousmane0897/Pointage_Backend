package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.FournisseursRepriseMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Reprise des fournisseurs en texte (lot 1 / 1f), voir {@link FournisseursRepriseMigration}. */
@ChangeUnit(id = FournisseursRepriseMigration.ID, order = "0050", author = "lot1-1f")
public class C0050FournisseursReprise {

    private final FournisseursRepriseMigration migration;

    public C0050FournisseursReprise(FournisseursRepriseMigration migration) {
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
