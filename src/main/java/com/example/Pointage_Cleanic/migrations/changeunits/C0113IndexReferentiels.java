package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index des référentiels employé et site (lot 1 / 1d), d'après {@link IndexesAttendus} : téléphone
 * unique des fiches (après la 0031, qui retire les valeurs en double et les garde dans
 * {@code telephoneOrigine}), affectations par {@code siteId}, ids historiques des fiches legacy
 * rapprochées, client du site. Non transactionnelle, comme les ChangeUnits d'index précédentes.
 */
@ChangeUnit(id = "0113-index-referentiels", order = "0113", author = "lot1-1d", transactional = false)
public class C0113IndexReferentiels {

    private static final String ID = "0113-index-referentiels";

    private final CreateurIndex createurIndex;

    public C0113IndexReferentiels(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.REFERENTIELS, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
