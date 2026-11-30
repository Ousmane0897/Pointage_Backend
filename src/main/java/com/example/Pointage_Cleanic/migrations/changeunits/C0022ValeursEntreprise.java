package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.ValeursEntrepriseInitiales;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/** Identité de l'entreprise en paramètres (lot 1 / 1c, D16), voir {@link ValeursEntrepriseInitiales}. */
@ChangeUnit(id = ValeursEntrepriseInitiales.ID, order = "0022", author = "lot1-1c")
public class C0022ValeursEntreprise {

    private final ValeursEntrepriseInitiales migration;

    public C0022ValeursEntreprise(ValeursEntrepriseInitiales migration) {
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
