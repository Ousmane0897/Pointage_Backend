package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ControlesTerrainControleurMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Contrôles Terrain : compte saisi par, contrôleur = fiche du compte (1d-2), voir {@link ControlesTerrainControleurMigration}. */
@ChangeUnit(id = ControlesTerrainControleurMigration.ID, order = "0036", author = "lot1-1d2")
public class C0036ControlesTerrainControleur {

    private final ControlesTerrainControleurMigration migration;

    public C0036ControlesTerrainControleur(ControlesTerrainControleurMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Transactionnelle : en cas d'échec, la base annule tout ; rien à défaire à la main.
    }
}
