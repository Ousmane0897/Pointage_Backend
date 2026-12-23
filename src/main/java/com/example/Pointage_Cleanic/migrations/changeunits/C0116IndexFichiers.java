package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index des fichiers (lot 1 / 1i), d'après {@link IndexesAttendus} : fichiers d'un propriétaire par
 * statut, empreinte sha256, référence GridFS ; index de GridFS ({@code fs.files}, {@code fs.chunks})
 * sous les noms que leur donne le pilote. Jouée avant la reprise 0055 (ordre des ChangeUnits : 0055
 * passe avant 0116, mais le pilote crée les mêmes index au premier dépôt, sans conflit de définition).
 * Non transactionnelle, comme les ChangeUnits d'index précédentes.
 */
@ChangeUnit(id = "0116-index-fichiers", order = "0116", author = "lot1-1i", transactional = false)
public class C0116IndexFichiers {

    private static final String ID = "0116-index-fichiers";

    private final CreateurIndex createurIndex;

    public C0116IndexFichiers(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.FICHIERS, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
