package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ParametresCongesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Barème des congés vers les paramètres datés (lot 1 / 1c, D7), voir {@link ParametresCongesMigration}.
 * Non transactionnelle (renommage de collection) ; rejouable.
 */
@ChangeUnit(id = ParametresCongesMigration.ID, order = "0015", author = "lot1-1c", transactional = false)
public class C0015ParametresConges {

    private final ParametresCongesMigration migration;

    public C0015ParametresConges(ParametresCongesMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Rejouable : un nouvel essai reprend les clés manquantes et archive le singleton s'il reste.
    }
}
