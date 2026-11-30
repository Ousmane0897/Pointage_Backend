package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.SeuilsStockMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Seuils Stock vers les paramètres datés (lot 1 / 1c, D7), voir {@link SeuilsStockMigration}. */
@ChangeUnit(id = SeuilsStockMigration.ID, order = "0020", author = "lot1-1c")
public class C0020SeuilsStock {

    private final SeuilsStockMigration migration;

    public C0020SeuilsStock(SeuilsStockMigration migration) {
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
