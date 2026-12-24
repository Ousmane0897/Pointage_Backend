package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.FichiersGridFsMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Fichiers des documents copiés dans GridFS, phase 1 (lot 1 / 1i), <b>non transactionnelle</b> : le
 * contenu se dépose hors transaction, une transaction par lot. Reprenable : interrompue, elle n'est pas
 * inscrite au registre et repart au démarrage suivant. Voir {@link FichiersGridFsMigration}.
 */
@ChangeUnit(id = FichiersGridFsMigration.ID, order = "0055", author = "lot1-1i", transactional = false)
public class C0055FichiersGridFs {

    private final FichiersGridFsMigration migration;

    public C0055FichiersGridFs(FichiersGridFsMigration migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les octets restent dans les documents ; retour arrière par la sauvegarde (annexe 1i).
    }
}
