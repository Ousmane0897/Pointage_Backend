package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ArticlesRenommageMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** {@code stockv2_produits} renommée {@code articles} (lot 1 / 1e), non transactionnelle, voir {@link ArticlesRenommageMigration}. */
@ChangeUnit(id = ArticlesRenommageMigration.ID, order = "0039", author = "lot1-1e", transactional = false)
public class C0039ArticlesRenommage {

    private final ArticlesRenommageMigration migration;

    public C0039ArticlesRenommage(ArticlesRenommageMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Non transactionnelle et rejouable : le renommage inverse est une procédure (annexe 1e).
    }
}
