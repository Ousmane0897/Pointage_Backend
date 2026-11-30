package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ParametresEscaladeMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Paramètres d'escalade Terrain vers les paramètres datés (lot 1 / 1c, D7), voir
 * {@link ParametresEscaladeMigration}. Non transactionnelle (renommage de collection) ; rejouable.
 */
@ChangeUnit(id = ParametresEscaladeMigration.ID, order = "0016", author = "lot1-1c", transactional = false)
public class C0016ParametresEscalade {

    private final ParametresEscaladeMigration migration;

    public C0016ParametresEscalade(ParametresEscaladeMigration migration) {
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
