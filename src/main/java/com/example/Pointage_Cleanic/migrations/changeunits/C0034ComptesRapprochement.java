package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ComptesRapprochementMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Comptes sans fiche du Personnel rattachés par règle sûre, sinon cas à trancher (lot 1 / 1d), voir {@link ComptesRapprochementMigration}. */
@ChangeUnit(id = ComptesRapprochementMigration.ID, order = "0034", author = "lot1-1d")
public class C0034ComptesRapprochement {

    private final ComptesRapprochementMigration migration;

    public C0034ComptesRapprochement(ComptesRapprochementMigration migration) {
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
