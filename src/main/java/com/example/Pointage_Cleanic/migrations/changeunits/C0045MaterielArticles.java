package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.MaterielArticlesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Parc matériel regroupé et rattaché aux articles sur décision (lot 1 / 1e), voir {@link MaterielArticlesMigration}. */
@ChangeUnit(id = MaterielArticlesMigration.ID, order = "0045", author = "lot1-1e")
public class C0045MaterielArticles {

    private final MaterielArticlesMigration migration;

    public C0045MaterielArticles(MaterielArticlesMigration migration) {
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
