package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.SitesReferentielMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Référentiel site (lot 1 / 1d, D8) : version initiale et rapport ({@link SitesReferentielMigration}). */
@ChangeUnit(id = SitesReferentielMigration.ID, order = "0029", author = "lot1-1d")
public class C0029SitesReferentiel {

    private final SitesReferentielMigration migration;

    public C0029SitesReferentiel(SitesReferentielMigration migration) {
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
