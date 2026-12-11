package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.E2eReferentielsSeed;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.context.annotation.Profile;

/**
 * Essais de bout en bout : Référentiels du lot 1 / 1d (sites, fiches, cas de rapprochement, alerte escaladée). Profil e2e seulement, base dont le nom contient « e2e »
 * (jamais en production). Base remise à zéro à chaque lancement de {@code npm run e2e}.
 */
@ChangeUnit(id = "9103-e2e-referentiels", order = "9103", author = "lot1-1d")
@Profile("e2e")
public class C9103E2eReferentiels {

    private final E2eReferentielsSeed migration;

    public C9103E2eReferentiels(E2eReferentielsSeed migration) {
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
