package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.SitesAffectationsMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Affectations RH rattachées aux sites par {@code siteId} (lot 1 / 1d, conception §3.2). */
@ChangeUnit(id = SitesAffectationsMigration.ID, order = "0030", author = "lot1-1d")
public class C0030SitesAffectations {

    private final SitesAffectationsMigration migration;

    public C0030SitesAffectations(SitesAffectationsMigration migration) {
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
