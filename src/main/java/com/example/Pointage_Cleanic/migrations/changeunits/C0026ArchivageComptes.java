package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ArchivageComptesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Renommage de {@code login} et {@code utilisateur} en {@code archive_*} (lot 1 / 1g), non transactionnel (C4), voir {@link ArchivageComptesMigration}. */
@ChangeUnit(id = ArchivageComptesMigration.ID, order = "0026", author = "lot1-1g", transactional = false)
public class C0026ArchivageComptes {

    private final ArchivageComptesMigration migration;

    public C0026ArchivageComptes(ArchivageComptesMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Non transactionnelle et rejouable : rien à défaire, le renommage inverse est une procédure (annexe 1g).
    }
}
