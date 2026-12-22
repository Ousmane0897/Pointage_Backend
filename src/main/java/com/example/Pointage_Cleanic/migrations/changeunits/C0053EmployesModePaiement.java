package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.EmployesModePaiementMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Mode de paiement des employés (lot 1 / 1f), voir {@link EmployesModePaiementMigration}. */
@ChangeUnit(id = EmployesModePaiementMigration.ID, order = "0053", author = "lot1-1f")
public class C0053EmployesModePaiement {

    private final EmployesModePaiementMigration migration;

    public C0053EmployesModePaiement(EmployesModePaiementMigration migration) {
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
