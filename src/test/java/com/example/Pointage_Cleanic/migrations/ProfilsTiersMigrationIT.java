package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ChangeUnit 0054 (lot 1 / 1f) : sur une base où la 0024 est passée avant 1f, les profils de départ
 * reçoivent les droits des tiers (Commercial, Finances, référentiels clients et fournisseurs ; DIRECTION
 * VALIDATION sur {@code commercial.contrats}) ; jamais un niveau baissé ; rejeu sans effet.
 */
class ProfilsTiersMigrationIT extends SecuriteITBase {

    private static final List<String> CODES = List.of(Profil.DIRECTION, "RESPONSABLE_COMMERCIAL", "RESPONSABLE_STOCK", "COMPTABLE");

    @Autowired private ProfilsTiersMigration migration;

    @Test
    void profils_de_depart_releves_sans_baisser_et_rejeu_sans_effet() {
        Map<String, List<Profil.DroitSousRubrique>> origines = new HashMap<>();
        CODES.forEach(c -> origines.put(c, profil(c).getDroits()));
        Query rapports = new Query(Criteria.where("migrationId").is(ProfilsTiersMigration.ID));
        try {
            // Base d'avant 1f : aucun droit des tiers sur les profils de départ.
            for (String code : CODES) {
                Map<String, NiveauDroit> sans = profil(code).droitsParCle();
                migration.cles().forEach(sans::remove);
                enregistrer(code, sans);
            }
            Map<String, NiveauDroit> stock = profil("RESPONSABLE_STOCK").droitsParCle();
            stock.put("referentiels.fournisseurs", NiveauDroit.SAISIE);
            enregistrer("RESPONSABLE_STOCK", stock);
            mongoTemplate.remove(rapports, RapportMigration.COLLECTION);

            migration.executer();

            assertThat(profil(Profil.DIRECTION).droitsParCle())
                    .containsEntry("commercial.contrats", NiveauDroit.VALIDATION)
                    .containsEntry("commercial.clients", NiveauDroit.LECTURE)
                    .containsEntry("finances.fournisseurs", NiveauDroit.LECTURE);
            assertThat(profil("RESPONSABLE_COMMERCIAL").droitsParCle())
                    .containsEntry("commercial.clients", NiveauDroit.TOUT)
                    .containsEntry("commercial.contrats", NiveauDroit.TOUT)
                    .containsEntry("referentiels.clients", NiveauDroit.LECTURE);
            assertThat(profil("COMPTABLE").droitsParCle()).containsEntry("finances.fournisseurs", NiveauDroit.SAISIE);
            assertThat(profil("RESPONSABLE_STOCK").droitsParCle())
                    .as("jamais baissé").containsEntry("referentiels.fournisseurs", NiveauDroit.SAISIE)
                    .containsEntry("referentiels.clients", NiveauDroit.LECTURE);
            assertThat(profil(Profil.ADMIN).droitsParCle().getOrDefault("referentiels.clients", NiveauDroit.AUCUN))
                    .as("ADMIN ne lit pas les référentiels").isEqualTo(NiveauDroit.AUCUN);
            assertThat(mongoTemplate.count(rapports, RapportMigration.COLLECTION)).isEqualTo(1);

            migration.executer();
            assertThat(mongoTemplate.count(rapports, RapportMigration.COLLECTION)).as("rejeu sans effet").isEqualTo(1);
        } finally {
            origines.forEach((code, droits) -> {
                Profil p = profil(code);
                p.setDroits(droits);
                mongoTemplate.save(p);
            });
            mongoTemplate.remove(rapports, RapportMigration.COLLECTION);
            serviceDroits.invaliderTout();
        }
    }

    private void enregistrer(String code, Map<String, NiveauDroit> droits) {
        Profil p = profil(code);
        p.setDroits(Profil.versListe(droits));
        mongoTemplate.save(p);
    }
}
