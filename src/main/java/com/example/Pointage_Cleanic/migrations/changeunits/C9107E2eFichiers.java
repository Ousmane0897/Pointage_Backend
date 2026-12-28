package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.E2eFichiersSeed;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.context.annotation.Profile;

/**
 * Essais de bout en bout : fichiers repris par la 0055 (article, document RH, sanction), pièce libre
 * et cas « Fichiers à vérifier » (1i). Profil e2e seulement, base dont le nom contient « e2e »
 * (jamais en production). Base remise à zéro à chaque lancement de {@code npm run e2e}.
 * <b>Non transactionnelle</b>, comme la 0055 qu'elle rejoue (le contenu se dépose hors transaction).
 */
@ChangeUnit(id = "9107-e2e-fichiers", order = "9107", author = "lot1-1i", transactional = false)
@Profile("e2e")
public class C9107E2eFichiers {

    private final E2eFichiersSeed migration;

    public C9107E2eFichiers(E2eFichiersSeed migration) {
        this.migration = migration;
    }

    @Execution
    public void executer() {
        migration.executer();
    }

    @RollbackExecution
    public void annuler() {
        // Base e2e remise à zéro à chaque lancement : rien à défaire à la main.
    }
}
