package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index des tiers (lot 1 / 1f), d'après {@link IndexesAttendus} : code et NINEA uniques (partiels),
 * raison sociale normalisée et état des clients et des fournisseurs ; numéro unique (partiel), client,
 * sites et statut des contrats clients ; identifiants de tiers des bons, des réceptions chimie et des
 * chantiers (après les reprises 0049 et 0050). Non transactionnelle, comme les ChangeUnits d'index
 * précédentes.
 */
@ChangeUnit(id = "0115-index-tiers", order = "0115", author = "lot1-1f", transactional = false)
public class C0115IndexTiers {

    private static final String ID = "0115-index-tiers";

    private final CreateurIndex createurIndex;

    public C0115IndexTiers(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.TIERS, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
