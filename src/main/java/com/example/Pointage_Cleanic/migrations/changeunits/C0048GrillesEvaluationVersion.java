package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.GrillesEvaluationVersionMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Grilles d'évaluation RH : {@code version: 0} posé pour le verrou optimiste, voir {@link GrillesEvaluationVersionMigration}. */
@ChangeUnit(id = GrillesEvaluationVersionMigration.ID, order = "0048", author = "correctifs-e2e-1d2")
public class C0048GrillesEvaluationVersion {

    private final GrillesEvaluationVersionMigration migration;

    public C0048GrillesEvaluationVersion(GrillesEvaluationVersionMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Transactionnelle : en cas d'échec, la base annule tout ; rien à défaire à la main.
    }
}
