package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.DossiersSuperieurNomMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Fiches : nom du supérieur hiérarchique effacé, résolu à la lecture (1d-2), voir {@link DossiersSuperieurNomMigration}. */
@ChangeUnit(id = DossiersSuperieurNomMigration.ID, order = "0038", author = "lot1-1d2")
public class C0038DossiersSuperieurNom {

    private final DossiersSuperieurNomMigration migration;

    public C0038DossiersSuperieurNom(DossiersSuperieurNomMigration migration) {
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
