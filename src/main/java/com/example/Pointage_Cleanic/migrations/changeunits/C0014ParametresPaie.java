package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ParametresPaieMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Paramètres de paie vers les paramètres datés (lot 1 / 1c, D7), voir {@link ParametresPaieMigration}.
 * Non transactionnelle : le renommage d'une collection n'est pas permis dans une transaction ;
 * la migration est rejouable (clés déjà écrites ignorées, archive faite une fois).
 */
@ChangeUnit(id = ParametresPaieMigration.ID, order = "0014", author = "lot1-1c", transactional = false)
public class C0014ParametresPaie {

    private final ParametresPaieMigration migration;

    public C0014ParametresPaie(ParametresPaieMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Rejouable : un nouvel essai reprend les clés manquantes et archive le singleton s'il reste.
    }
}
