package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ArchivageEmployesLegacyMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Renommage de {@code employes_complet} et {@code employes} en {@code archive_*} (lot 1 / 1d), non transactionnel, voir {@link ArchivageEmployesLegacyMigration}. */
@ChangeUnit(id = ArchivageEmployesLegacyMigration.ID, order = "0033", author = "lot1-1d", transactional = false)
public class C0033ArchivageEmployesLegacy {

    private final ArchivageEmployesLegacyMigration migration;

    public C0033ArchivageEmployesLegacy(ArchivageEmployesLegacyMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Non transactionnelle et rejouable : rien à défaire, le renommage inverse est une procédure (annexe 1d).
    }
}
