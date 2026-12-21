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

    @Test
    void actions_propres_a_une_migration_idcible_facultatif() throws IOException {
        Map<String, DecisionsMigration.DecisionLibre> d = DecisionsMigration.lireActions("0052", java.util.Set.of("EMPLOYEUR", "EMPLOYE", "IGNORER"),
                new BufferedReader(new StringReader("""
                        idSource;action;idCible;auteur;date
                        G1:rib;employe;M-001;DRH;2026-12-21
                        G1:numeroIpres;EMPLOYEUR;;DRH;2026-12-21
                        """)));
        assertThat(d.get("G1:rib")).isEqualTo(new DecisionsMigration.DecisionLibre("G1:rib", "EMPLOYE", "M-001", "DRH",
                LocalDate.of(2026, 12, 21)));
        assertThat(d.get("G1:numeroIpres").idCible()).isNull();
    }

    @Test
    void action_hors_de_la_migration_ou_doublon_refusent_le_fichier() {
        java.util.Set<String> actions = java.util.Set.of("EMPLOYEUR", "IGNORER");
        assertThatThrownBy(() -> DecisionsMigration.lireActions("0052", actions,
                new BufferedReader(new StringReader("G1:rib;LIER;x;DRH;2026-12-21"))))
                .hasMessageContaining("ligne 1").hasMessageContaining("action inconnue");
        assertThatThrownBy(() -> DecisionsMigration.lireActions("0052", actions,
                new BufferedReader(new StringReader("G1:rib;IGNORER;;DRH;2026-12-21\nG1:rib;EMPLOYEUR;;DRH;2026-12-21"))))
                .hasMessageContaining("ligne 2").hasMessageContaining("deux décisions");
    }
}
