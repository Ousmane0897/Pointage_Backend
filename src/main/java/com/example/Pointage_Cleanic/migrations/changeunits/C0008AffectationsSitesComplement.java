package com.example.Pointage_Cleanic.migrations.changeunits;

import com.example.Pointage_Cleanic.migrations.AffectationSiteBackfillMigration;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;

/**
 * Dérive et complète les affectations des dossiers (ex-runner @Order 1200). Rejouée à chaque
 * démarrage jusqu'à 1d ; depuis 1d, une seule fois : l'écriture du dossier pose elle-même ids,
 * sites rattachés ({@code siteId}) et {@code siteAffecte}, et la 0030 rattache l'existant.
 */
@ChangeUnit(id = "0008-affectations-sites-complement", order = "0008", author = "lot1-1a")
public class C0008AffectationsSitesComplement {

    private final AffectationSiteBackfillMigration migration;

    public C0008AffectationsSitesComplement(AffectationSiteBackfillMigration migration) {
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
