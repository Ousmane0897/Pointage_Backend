package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ArchivageProduitsLegacyMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Ancien catalogue archivé en archive_produits (lot 1 / 1e), non transactionnelle, voir {@link ArchivageProduitsLegacyMigration}. */
@ChangeUnit(id = ArchivageProduitsLegacyMigration.ID, order = "0042", author = "lot1-1e", transactional = false)
public class C0042ArchivageProduitsLegacy {

    private final ArchivageProduitsLegacyMigration migration;

    public C0042ArchivageProduitsLegacy(ArchivageProduitsLegacyMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Renommage inverse : procédure de l'annexe 1e de basculement-v3.md.
    }
}
