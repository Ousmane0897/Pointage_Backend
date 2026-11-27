package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index des paramètres datés ({@code parametres}) (lot 1 / 1c, décision D7), d'après
 * {@link IndexesAttendus}. Non transactionnelle, comme les ChangeUnits d'index précédentes.
 */
@ChangeUnit(id = "0110-index-parametres", order = "0110", author = "lot1-1c", transactional = false)
public class C0110IndexParametres {

    private static final String ID = "0110-index-parametres";

    private final CreateurIndex createurIndex;

    public C0110IndexParametres(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.PARAMETRES, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
