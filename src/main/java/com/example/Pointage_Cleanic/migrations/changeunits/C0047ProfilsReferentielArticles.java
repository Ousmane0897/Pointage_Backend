package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ProfilsReferentielArticlesMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Droit {@code referentiels.articles} porté sur les profils de départ existants (lot 1 / 1e), voir {@link ProfilsReferentielArticlesMigration}. */
@ChangeUnit(id = ProfilsReferentielArticlesMigration.ID, order = "0047", author = "lot1-1e")
public class C0047ProfilsReferentielArticles {

    private final ProfilsReferentielArticlesMigration migration;

    public C0047ProfilsReferentielArticles(ProfilsReferentielArticlesMigration migration) {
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
