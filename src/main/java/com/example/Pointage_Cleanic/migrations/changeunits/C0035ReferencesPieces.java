package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ReferencesPiecesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Contrôle sans écriture des références des pièces vers les fiches du Personnel (1d-2), voir {@link ReferencesPiecesMigration}. */
@ChangeUnit(id = ReferencesPiecesMigration.ID, order = "0035", author = "lot1-1d2")
public class C0035ReferencesPieces {

    private final ReferencesPiecesMigration migration;

    public C0035ReferencesPieces(ReferencesPiecesMigration migration) {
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
