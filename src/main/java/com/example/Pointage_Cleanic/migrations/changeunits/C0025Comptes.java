package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ComptesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Comptes d'avant 1g vers {@code comptes} (lot 1 / 1g, D9), copie transactionnelle, voir {@link ComptesMigration}. */
@ChangeUnit(id = ComptesMigration.ID, order = "0025", author = "lot1-1g")
public class C0025Comptes {

    private final ComptesMigration migration;

    public C0025Comptes(ComptesMigration migration) {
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
