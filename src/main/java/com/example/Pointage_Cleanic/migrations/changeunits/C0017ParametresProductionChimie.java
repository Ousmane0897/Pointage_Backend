package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.SingletonsModulesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Tolérance de la production chimie vers les paramètres datés (lot 1 / 1c), voir {@link SingletonsModulesMigration}. */
@ChangeUnit(id = SingletonsModulesMigration.ID_CHIMIE, order = "0017", author = "lot1-1c", transactional = false)
public class C0017ParametresProductionChimie {

    private final SingletonsModulesMigration migration;

    public C0017ParametresProductionChimie(SingletonsModulesMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.productionChimie();
    }

    @RollbackExecution
    public void annuler() {
        // Rejouable : un nouvel essai écrit la clé si elle manque et archive le singleton s'il reste.
    }
}
