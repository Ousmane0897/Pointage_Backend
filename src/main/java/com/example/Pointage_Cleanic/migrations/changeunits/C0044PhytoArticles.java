package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.PhytoArticlesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Produits phyto rattachés aux articles (lot 1 / 1e), voir {@link PhytoArticlesMigration}. */
@ChangeUnit(id = PhytoArticlesMigration.ID, order = "0044", author = "lot1-1e")
public class C0044PhytoArticles {

    private final PhytoArticlesMigration migration;

    public C0044PhytoArticles(PhytoArticlesMigration migration) {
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
