package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.RevueProfilsMigresMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Rapport de revue des profils MIGRE-* (lot 1 / 1g), lecture seule, voir {@link RevueProfilsMigresMigration}. */
@ChangeUnit(id = RevueProfilsMigresMigration.ID, order = "0028", author = "lot1-1g")
public class C0028RevueProfilsMigres {

    private final RevueProfilsMigresMigration migration;

    public C0028RevueProfilsMigres(RevueProfilsMigresMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Lecture seule : seul un rapport est écrit, rien à défaire.
    }
}
