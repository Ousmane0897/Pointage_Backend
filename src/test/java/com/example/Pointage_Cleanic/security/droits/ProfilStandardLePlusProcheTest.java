package com.example.Pointage_Cleanic.security.droits;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.droits.ProfilStandardLePlusProche.Proximite;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ProfilStandardLePlusProcheTest {

    private static Profil profil(String code, Map<String, NiveauDroit> droits, Set<DroitSensible> sensibles) {
        return Profil.builder().code(code).libelle(code).droits(Profil.versListe(droits))
                .droitsSensibles(sensibles.isEmpty() ? EnumSet.noneOf(DroitSensible.class) : EnumSet.copyOf(sensibles))
                .build();
    }

    @Test
    void magasinier_migre_proche_du_magasinier_avec_ses_sensibles_en_trop() {
        Profil magasinier = profil("MAGASINIER",
                Map.of("stock.bonsEntree", NiveauDroit.SAISIE, "stock.inventaires", NiveauDroit.SAISIE), Set.of());
        Profil rh = profil("RESPONSABLE_RH", Map.of("rh.absences", NiveauDroit.TOUT), Set.of(DroitSensible.SALAIRES));
        Profil migre = profil("MIGRE-6",
                Map.of("stock.bonsEntree", NiveauDroit.SAISIE, "stock.inventaires", NiveauDroit.SAISIE,
                        "stock.chantiers", NiveauDroit.VALIDATION),
                Set.of(DroitSensible.CA_SITES, DroitSensible.PRIX_ACHAT));

        Proximite p = ProfilStandardLePlusProche.pour(migre, List.of(rh, magasinier));

        assertThat(p.code()).isEqualTo("MAGASINIER");
        assertThat(p.distance()).isEqualTo(3);
        assertThat(p.enTrop()).containsEntry("stock.chantiers", "VALIDATION → AUCUN");
        assertThat(p.enMoins()).isEmpty();
        assertThat(p.sensiblesEnTrop()).containsExactlyInAnyOrder(DroitSensible.CA_SITES, DroitSensible.PRIX_ACHAT);
        assertThat(p.sensiblesEnMoins()).isEmpty();
    }

    @Test
    void niveaux_differents_comptent_dans_les_deux_sens_et_direction_admin_sont_exclus() {
        Profil direction = profil(Profil.DIRECTION, Map.of("rh.conges", NiveauDroit.LECTURE), Set.of());
        Profil admin = profil(Profil.ADMIN, Map.of(), Set.of());
        Profil superviseur = profil("SUPERVISEUR_TERRAIN",
                Map.of("terrain.planning", NiveauDroit.SAISIE, "terrain.alertes", NiveauDroit.SAISIE), Set.of());
        Profil migre = profil("MIGRE-11", Map.of("terrain.planning", NiveauDroit.VALIDATION), Set.of(DroitSensible.EXPORTER));

        Proximite p = ProfilStandardLePlusProche.pour(migre, List.of(direction, admin, superviseur));

        assertThat(p.code()).isEqualTo("SUPERVISEUR_TERRAIN");
        assertThat(p.enTrop()).containsExactly(Map.entry("terrain.planning", "VALIDATION → SAISIE"));
        assertThat(p.enMoins()).containsExactly(Map.entry("terrain.alertes", "AUCUN → SAISIE"));
        assertThat(p.sensiblesEnTrop()).containsExactly(DroitSensible.EXPORTER);
        assertThat(p.distance()).isEqualTo(3);
    }

    @Test
    void a_distance_egale_le_profil_qui_laisse_le_moins_d_acces_en_trop_l_emporte() {
        Profil migre = profil("MIGRE-2", Map.of("rh.formations", NiveauDroit.LECTURE,
                "rh.sanctions", NiveauDroit.LECTURE), Set.of());
        Profil moins = profil("A_MOINS", Map.of("rh.formations", NiveauDroit.LECTURE), Set.of());  // 1 en trop
        Profil plus = profil("B_PLUS", Map.of("rh.formations", NiveauDroit.LECTURE,
                "rh.sanctions", NiveauDroit.LECTURE, "rh.evaluations", NiveauDroit.LECTURE), Set.of()); // 1 en moins
        assertThat(ProfilStandardLePlusProche.pour(migre, List.of(moins, plus)).code()).isEqualTo("B_PLUS");
    }

    @Test
    void un_profil_sans_sous_rubrique_commune_n_est_jamais_retenu() {
        Profil migre = profil("MIGRE-6", Map.of("stock.bonsEntree", NiveauDroit.SAISIE), Set.of(DroitSensible.PRIX_ACHAT));
        Profil comptable = profil("COMPTABLE", Map.of(), Set.of(DroitSensible.PRIX_ACHAT));       // distance 1, mais rien en commun
        Profil magasinier = profil("MAGASINIER", Map.of("stock.bonsEntree", NiveauDroit.SAISIE,
                "stock.inventaires", NiveauDroit.SAISIE, "stock.catalogue", NiveauDroit.LECTURE), Set.of());
        assertThat(ProfilStandardLePlusProche.pour(migre, List.of(comptable, magasinier)).code()).isEqualTo("MAGASINIER");
        assertThat(ProfilStandardLePlusProche.pour(migre, List.of(comptable))).isNull();
        assertThat(ProfilStandardLePlusProche.pour(migre, List.of())).isNull();
    }
}
