package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index des comptes, profils, jetons de rafraîchissement, tentatives de connexion, codes à usage
 * unique et journal des accès (lot 1 / 1g, D9, D6), d'après {@link IndexesAttendus}. Joue après
 * la copie des comptes (0025) : un e-mail en double y aurait déjà été refusé avec son rapport.
 * Non transactionnelle, comme les ChangeUnits d'index précédentes.
 */
@ChangeUnit(id = "0112-index-comptes", order = "0112", author = "lot1-1g", transactional = false)
public class C0112IndexComptes {

    private static final String ID = "0112-index-comptes";

    private final CreateurIndex createurIndex;

    public C0112IndexComptes(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.COMPTES, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
