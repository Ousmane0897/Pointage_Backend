package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ProfilsTiersMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Droits des tiers portés sur les profils de départ existants (lot 1 / 1f), voir {@link ProfilsTiersMigration}. */
@ChangeUnit(id = ProfilsTiersMigration.ID, order = "0054", author = "lot1-1f")
public class C0054ProfilsTiers {

    private final ProfilsTiersMigration migration;

    public C0054ProfilsTiers(ProfilsTiersMigration migration) {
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
