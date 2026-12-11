package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.DossiersNormalisationMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Fiches du Personnel : téléphone E.164, doublons internes rapportés sans fusion (lot 1 / 1d). */
@ChangeUnit(id = DossiersNormalisationMigration.ID, order = "0031", author = "lot1-1d")
public class C0031DossiersNormalisation {

    private final DossiersNormalisationMigration migration;

    public C0031DossiersNormalisation(DossiersNormalisationMigration migration) {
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
