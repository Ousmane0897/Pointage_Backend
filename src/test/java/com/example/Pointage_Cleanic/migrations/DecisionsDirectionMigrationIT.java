package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.security.droits.ProfilsDeDepart;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ChangeUnit 0027 (lot 1 / 1g, point d'arrêt 2 du 02/12) : le profil DIRECTION d'une base où la
 * 0024 est déjà passée reçoit {@code terrain.alertes} en SAISIE (CDC §6.4) ; jamais de baisse ;
 * rejouable sans effet.
 */
class DecisionsDirectionMigrationIT extends SecuriteITBase {

    @Autowired DecisionsDirectionMigration migration;

    private Profil direction() {
        return profilRepository.findByCode(Profil.DIRECTION).orElseThrow();
    }

    private void fixer(String cle, NiveauDroit niveau) {
        Profil p = direction();
        Map<String, NiveauDroit> d = p.droitsParCle();
        d.put(cle, niveau);
        p.setDroits(Profil.versListe(d));
        profilRepository.save(p);
    }

    private long rapports() {
        return mongoTemplate.count(new Query(Criteria.where("migrationId").is(DecisionsDirectionMigration.ID)),
                "migration_rapports");
    }

    @AfterEach
    void remettre() {
        fixer("terrain.alertes", NiveauDroit.SAISIE);
    }

    @Test
    void base_ou_la_0024_est_passee_avant_le_droit_sur_les_alertes() {
        assertThat(ProfilsDeDepart.DECISIONS_DIRECTION).containsEntry("terrain.alertes", NiveauDroit.SAISIE);
        fixer("terrain.alertes", NiveauDroit.LECTURE);
        long avant = rapports();

        migration.executer();

        assertThat(direction().niveau("terrain.alertes")).isEqualTo(NiveauDroit.SAISIE);
        assertThat(rapports()).isEqualTo(avant + 1);
        Document r = mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(DecisionsDirectionMigration.ID))
                .with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "le")),
                Document.class, "migration_rapports");
        assertThat(r.get("sources", Document.class).getList("DIRECTION", String.class))
                .containsExactly("terrain.alertes : LECTURE → SAISIE");

        migration.executer();
        assertThat(rapports()).as("rejouable sans effet").isEqualTo(avant + 1);
    }

    @Test
    void un_niveau_plus_haut_n_est_jamais_baisse() {
        fixer("terrain.alertes", NiveauDroit.TOUT);
        long avant = rapports();
        migration.executer();
        assertThat(direction().niveau("terrain.alertes")).isEqualTo(NiveauDroit.TOUT);
        assertThat(rapports()).isEqualTo(avant);
        for (String cle : List.copyOf(ProfilsDeDepart.DECISIONS_DIRECTION.keySet())) {
            assertThat(direction().niveau(cle).auMoins(ProfilsDeDepart.DECISIONS_DIRECTION.get(cle))).as(cle).isTrue();
        }
    }
}
