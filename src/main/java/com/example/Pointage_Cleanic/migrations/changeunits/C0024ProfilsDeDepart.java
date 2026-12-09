package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ProfilsDeDepartMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Profils de départ du CDC §13 (lot 1 / 1g, D9), voir {@link ProfilsDeDepartMigration}. */
@ChangeUnit(id = ProfilsDeDepartMigration.ID, order = "0024", author = "lot1-1g")
public class C0024ProfilsDeDepart {

    private final ProfilsDeDepartMigration migration;

    public C0024ProfilsDeDepart(ProfilsDeDepartMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Transactionnelle : un échec annule toutes les écritures de la migration.
    }
}
