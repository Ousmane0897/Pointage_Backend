package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index du référentiel article et des magasins (lot 1 / 1e), d'après {@link IndexesAttendus} :
 * famille et état des articles, ids historiques, {@code articleId} unique de la matière première
 * et du produit phyto (après les rattachements 0043 et 0044), {@code articleId} du matériel, code
 * unique et site des magasins. L'index {@code code_unique} de la matière première a été supprimé
 * par la 0043. Non transactionnelle, comme les ChangeUnits d'index précédentes.
 */
@ChangeUnit(id = "0114-index-articles", order = "0114", author = "lot1-1e", transactional = false)
public class C0114IndexArticles {

    private static final String ID = "0114-index-articles";

    private final CreateurIndex createurIndex;

    public C0114IndexArticles(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.ARTICLES, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
