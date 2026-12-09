package com.example.Pointage_Cleanic.migrations.rapprochement;

import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Decision;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DecisionsMigrationTest {

    private static Map<String, Decision> lire(String contenu) throws IOException {
        return DecisionsMigration.lire("essai", new BufferedReader(new StringReader(contenu)));
    }

    @Test
    void lit_les_trois_actions_et_ignore_entete_commentaires_et_lignes_vides() throws IOException {
        Map<String, Decision> d = lire("""
                ﻿idSource;action;idCible;auteur;date
                # tranché en revue du 10/12
                a1;LIER;f9;RH;2026-12-10

                a2;creer;;RH;2026-12-10
                a3;IGNORER;;Direction;2026-12-11
                """);
        assertThat(d).hasSize(3);
        assertThat(d.get("a1")).isEqualTo(new Decision("a1", Action.LIER, "f9", "RH", LocalDate.of(2026, 12, 10)));
        assertThat(d.get("a2").action()).isEqualTo(Action.CREER);
        assertThat(d.get("a3").idCible()).isNull();
    }

    @Test
    void fichier_absent_aucune_decision() {
        assertThat(new DecisionsMigration().charger("migration-sans-fichier")).isEmpty();
    }

    @Test
    void ligne_mal_formee_refuse_la_migration() {
        assertThatThrownBy(() -> lire("a1;LIER;f9;RH\n")).hasMessageContaining("ligne 1").hasMessageContaining("5 colonnes");
        assertThatThrownBy(() -> lire("a1;FUSIONNER;;RH;2026-12-10\n")).hasMessageContaining("action inconnue");
        assertThatThrownBy(() -> lire("a1;LIER;;RH;2026-12-10\n")).hasMessageContaining("LIER exige idCible");
        assertThatThrownBy(() -> lire("a1;IGNORER;f9;RH;2026-12-10\n")).hasMessageContaining("n'admet pas");
        assertThatThrownBy(() -> lire("a1;IGNORER;;RH;10/12/2026\n")).hasMessageContaining("yyyy-MM-dd");
        assertThatThrownBy(() -> lire("a1;IGNORER;;;2026-12-10\n")).hasMessageContaining("auteur");
    }

    @Test
    void deux_decisions_pour_la_meme_source_refusent_la_migration() {
        assertThatThrownBy(() -> lire("a1;IGNORER;;RH;2026-12-10\na1;CREER;;RH;2026-12-10\n"))
                .hasMessageContaining("ligne 2").hasMessageContaining("même idSource");
    }
}
