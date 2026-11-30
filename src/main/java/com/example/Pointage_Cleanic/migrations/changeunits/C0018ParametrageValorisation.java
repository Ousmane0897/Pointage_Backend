package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.SingletonsModulesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Méthode de valorisation par défaut vers les paramètres datés (lot 1 / 1c), voir {@link SingletonsModulesMigration}. */
@ChangeUnit(id = SingletonsModulesMigration.ID_VALORISATION, order = "0018", author = "lot1-1c", transactional = false)
public class C0018ParametrageValorisation {

    private final SingletonsModulesMigration migration;

    public C0018ParametrageValorisation(SingletonsModulesMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.valorisation();
    }

    @RollbackExecution
    public void annuler() {
        // Rejouable : un nouvel essai écrit la clé si elle manque et archive le singleton s'il reste.
    }
}
