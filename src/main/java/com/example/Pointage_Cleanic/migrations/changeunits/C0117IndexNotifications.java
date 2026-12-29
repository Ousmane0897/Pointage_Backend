package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.index.CreateurIndex;
import com.example.Pointage_Cleanic.migrations.index.IndexesAttendus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Index des notifications et du journal des SMS (lot 1 / 1k, D14, D11), d'après
 * {@link IndexesAttendus} : {@code notifications.destinataire_lue_creeLe}, {@code sms_envoyes.compteId_le},
 * {@code numeroEmpreinte_le} et {@code expireLe_ttl} (30 jours). Aucune donnée écrite ; les deux
 * collections sont neuves en 1k. Non transactionnelle, comme les ChangeUnits d'index précédentes.
 */
@ChangeUnit(id = "0117-index-notifications", order = "0117", author = "lot1-1k", transactional = false)
public class C0117IndexNotifications {

    private static final String ID = "0117-index-notifications";

    private final CreateurIndex createurIndex;

    public C0117IndexNotifications(CreateurIndex createurIndex) {
        this.createurIndex = createurIndex;
    }

    @Execution
    public void executer() {
        createurIndex.creer(IndexesAttendus.NOTIFICATIONS, ID);
    }

    @RollbackExecution
    public void annuler() {
        // Rien à défaire : les index créés sont valides, et la création est idempotente.
    }
}
