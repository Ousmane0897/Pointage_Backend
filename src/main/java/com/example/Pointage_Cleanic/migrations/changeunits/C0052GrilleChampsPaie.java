package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.GrilleChampsPaieMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Champs de paie personnels de la grille à trancher (lot 1 / 1f), voir {@link GrilleChampsPaieMigration}. */
@ChangeUnit(id = GrilleChampsPaieMigration.ID, order = "0052", author = "lot1-1f")
public class C0052GrilleChampsPaie {

    private final GrilleChampsPaieMigration migration;

    public C0052GrilleChampsPaie(GrilleChampsPaieMigration migration) {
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
