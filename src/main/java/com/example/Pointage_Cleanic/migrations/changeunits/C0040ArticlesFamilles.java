package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ArticlesFamillesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Famille des articles depuis l'ancien type (lot 1 / 1e), transactionnelle, voir {@link ArticlesFamillesMigration}. */
@ChangeUnit(id = ArticlesFamillesMigration.ID, order = "0040", author = "lot1-1e")
public class C0040ArticlesFamilles {

    private final ArticlesFamillesMigration migration;

    public C0040ArticlesFamilles(ArticlesFamillesMigration migration) {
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
