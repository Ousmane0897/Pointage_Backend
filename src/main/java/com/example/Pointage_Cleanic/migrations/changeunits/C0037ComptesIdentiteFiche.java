package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ComptesIdentiteFicheMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Comptes reliés : copies de l'identité effacées, lues dans la fiche (1d-2), voir {@link ComptesIdentiteFicheMigration}. */
@ChangeUnit(id = ComptesIdentiteFicheMigration.ID, order = "0037", author = "lot1-1d2")
public class C0037ComptesIdentiteFiche {

    private final ComptesIdentiteFicheMigration migration;

    public C0037ComptesIdentiteFiche(ComptesIdentiteFicheMigration migration) {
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
