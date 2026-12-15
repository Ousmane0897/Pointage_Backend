package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ArticlesLegacyMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Ancien catalogue produits rapproché des articles (lot 1 / 1e), voir {@link ArticlesLegacyMigration}. */
@ChangeUnit(id = ArticlesLegacyMigration.ID, order = "0041", author = "lot1-1e")
public class C0041ArticlesLegacy {

    private final ArticlesLegacyMigration migration;

    public C0041ArticlesLegacy(ArticlesLegacyMigration migration) {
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
