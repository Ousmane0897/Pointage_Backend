package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.MatieresPremieresArticlesMigration;
import io.mongock.api.annotations.BeforeExecution;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackBeforeExecution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Matières premières rattachées aux articles (lot 1 / 1e), voir {@link MatieresPremieresArticlesMigration}.
 * La suppression de l'index {@code code_unique} passe avant, hors transaction (DDL).
 */
@ChangeUnit(id = MatieresPremieresArticlesMigration.ID, order = "0043", author = "lot1-1e")
public class C0043MatieresPremieresArticles {

    private final MatieresPremieresArticlesMigration migration;

    public C0043MatieresPremieresArticles(MatieresPremieresArticlesMigration migration) {
        this.migration = migration;
    }

    @BeforeExecution
    public void preparer() {
        migration.preparer();
    }

    @RollbackBeforeExecution
    public void annulerPreparation() {
        // L'index supprimé ne se recrée pas : le code est désormais lu dans l'article.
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
