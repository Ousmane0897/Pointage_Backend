package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.Enum.parametres.TypeParametre;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.exception.ParametreException;
import com.example.Pointage_Cleanic.repositories.parametres.ParametreRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Règles de D7 sur un dépôt en mémoire et une horloge fixée au 15/06/2026 (Dakar) : lecture à
 * date, repli sur le défaut du catalogue, date d'effet passée refusée (422), version atteinte
 * immuable (409), exception de la paie, bornes et motif.
 */
class ParametreServiceTest {

    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");
    private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 6, 15);

    private static final DefinitionParametre SEUIL = DefinitionParametre
            .de("stock.test.seuilPct", "stock", TypeParametre.DECIMAL)
            .libelle("Seuil de test").unite("%").bornes(0.0, 100.0).defaut(20.0).construire();
    private static final DefinitionParametre DORMANCE = DefinitionParametre
            .de("stock.test.dormance", "stock", TypeParametre.DUREE).defaut("P6M").construire();
    private static final DefinitionParametre TAUX_PAIE = DefinitionParametre
            .de("rh.test.taux", "rh", TypeParametre.DECIMAL).bornes(0.0, 1.0).defaut(0.05).premierDuMois()
            .construire();
    private static final DefinitionParametre METHODE = DefinitionParametre
            .de("stock.test.methode", "stock", TypeParametre.ENUM).permises("CUMP", "FIXE").defaut("FIXE")
            .construire();

    private final List<Parametre> base = new ArrayList<>();
    private ParametreService service;
    private boolean moisVerrouille;

    @BeforeEach
    void preparer() {
        ParametreRepository repository = mock(ParametreRepository.class);
        when(repository.findByCleOrderByDateEffetAsc(anyString())).thenAnswer(inv -> base.stream()
                .filter(p -> p.getCle().equals(inv.getArgument(0)))
                .sorted(java.util.Comparator.comparing(Parametre::getDateEffet)).toList());
        when(repository.save(any(Parametre.class))).thenAnswer(inv -> {
            Parametre p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId("v" + (base.size() + 1));
                base.add(p);
            }
            return p;
        });
        when(repository.findById(anyString())).thenAnswer(inv -> base.stream()
                .filter(p -> p.getId().equals(inv.getArgument(0))).findFirst());

        ExecuteurTransactionnel executeur = mock(ExecuteurTransactionnel.class);
        when(executeur.executer(any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());

        CurrentUserProvider utilisateur = mock(CurrentUserProvider.class);
        when(utilisateur.currentUserId()).thenReturn("u-admin");
        when(utilisateur.currentUserNom()).thenReturn("Admin Test");

        @SuppressWarnings("unchecked")
        ObjectProvider<VerrouPeriodePaie> verrou = mock(ObjectProvider.class);
        when(verrou.getIfAvailable()).thenReturn(mois -> moisVerrouille);

        Clock clock = Clock.fixed(AUJOURDHUI.atTime(10, 0).atZone(DAKAR).toInstant(), DAKAR);
        service = new ParametreService(repository, new CatalogueParametres(List.of(SEUIL, DORMANCE, TAUX_PAIE, METHODE)),
                executeur, mock(JournalAudit.class), utilisateur, clock, verrou, new ObjectMapper());
    }

    private void versionMigree(String cle, Object valeur, LocalDate date) {
        base.add(Parametre.builder().id("m" + base.size()).cle(cle).valeur(valeur).dateEffet(date)
                .origine(OrigineVersion.MIGRATION).annulee(false).build());
        service.invalider(cle);
    }

    @Test
    void sans_version_la_valeur_par_defaut_du_catalogue() {
        assertThat(service.decimalA(SEUIL.cle(), AUJOURDHUI)).isEqualTo(20.0);
        assertThat(service.dureeA(DORMANCE.cle(), AUJOURDHUI)).isEqualTo(Period.ofMonths(6));
    }

    @Test
    void lecture_avant_a_et_apres_la_date_d_effet() {
        versionMigree(SEUIL.cle(), 20.0, LocalDate.of(2000, 1, 1));
        versionMigree(SEUIL.cle(), 25.0, LocalDate.of(2026, 7, 1));

        assertThat(service.decimalA(SEUIL.cle(), LocalDate.of(2026, 6, 30))).isEqualTo(20.0);
        assertThat(service.decimalA(SEUIL.cle(), LocalDate.of(2026, 7, 1))).isEqualTo(25.0);
        assertThat(service.decimalA(SEUIL.cle(), LocalDate.of(2027, 1, 1))).isEqualTo(25.0);
        assertThat(service.decimalA(SEUIL.cle(), LocalDate.of(1999, 12, 31))).isEqualTo(20.0); // défaut
    }

    @Test
    void une_version_annulee_est_ignoree() {
        versionMigree(SEUIL.cle(), 20.0, LocalDate.of(2000, 1, 1));
        base.add(Parametre.builder().id("x").cle(SEUIL.cle()).valeur(90.0).dateEffet(LocalDate.of(2026, 6, 1))
                .annulee(true).build());
        service.invalider(SEUIL.cle());

        assertThat(service.decimalA(SEUIL.cle(), AUJOURDHUI)).isEqualTo(20.0);
    }

    @Test
    void programmer_aujourd_hui_ou_plus_tard_est_lu_a_partir_de_sa_date() {
        service.programmer(SEUIL.cle(), 30, AUJOURDHUI.plusDays(10), "Alignement sur le budget 2027");

        assertThat(service.decimalA(SEUIL.cle(), AUJOURDHUI)).isEqualTo(20.0);
        assertThat(service.decimalA(SEUIL.cle(), AUJOURDHUI.plusDays(10))).isEqualTo(30.0);
        assertThat(service.versions(SEUIL.cle())).singleElement()
                .satisfies(v -> {
                    assertThat(v.statut()).isEqualTo("FUTURE");
                    assertThat(v.origine()).isEqualTo(OrigineVersion.SAISIE);
                    assertThat(v.saisiPar()).isEqualTo("u-admin");
                });
    }

    @Test
    void date_d_effet_passee_refusee_422() {
        assertThatThrownBy(() -> service.programmer(SEUIL.cle(), 30, AUJOURDHUI.minusDays(1), "Correction a posteriori"))
                .isInstanceOfSatisfying(ParametreException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ParametreException.DATE_EFFET_PASSEE);
                    assertThat(e.getStatus().value()).isEqualTo(422);
                });
        assertThat(base).isEmpty();
    }

    @Test
    void valeur_hors_bornes_ou_hors_type_refusee_422() {
        assertThatThrownBy(() -> service.programmer(SEUIL.cle(), 120, AUJOURDHUI, "Valeur trop grande"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ParametreException.PARAMETRE_INVALIDE));
        assertThatThrownBy(() -> service.programmer(METHODE.cle(), "LIFO", AUJOURDHUI, "Méthode inconnue"))
                .isInstanceOf(ParametreException.class);
        assertThatThrownBy(() -> service.programmer(DORMANCE.cle(), "six mois", AUJOURDHUI, "Durée mal écrite"))
                .isInstanceOf(ParametreException.class);
        assertThat(base).isEmpty();
    }

    @Test
    void motif_obligatoire() {
        assertThatThrownBy(() -> service.programmer(SEUIL.cle(), 30, AUJOURDHUI, "court"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ParametreException.PARAMETRE_INVALIDE));
    }

    @Test
    void cle_inconnue_404() {
        assertThatThrownBy(() -> service.valeurA("stock.inconnu", AUJOURDHUI))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getStatus().value()).isEqualTo(404));
    }

    @Test
    void version_future_annulable_version_atteinte_immuable_409() {
        var future = service.programmer(SEUIL.cle(), 30, AUJOURDHUI.plusDays(1), "Essai d'une valeur future");
        var annulee = service.annuler(future.id(), "Décision reportée par la Direction");
        assertThat(annulee.statut()).isEqualTo("ANNULEE");
        assertThat(annulee.annulation().motif()).isEqualTo("Décision reportée par la Direction");
        assertThat(service.decimalA(SEUIL.cle(), AUJOURDHUI.plusDays(1))).isEqualTo(20.0);

        assertThatThrownBy(() -> service.annuler(future.id(), "Seconde annulation refusée"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getStatus().value()).isEqualTo(409));

        var dAujourdhui = service.programmer(SEUIL.cle(), 35, AUJOURDHUI, "Prend effet dès aujourd'hui");
        assertThatThrownBy(() -> service.annuler(dAujourdhui.id(), "Trop tard pour annuler"))
                .isInstanceOfSatisfying(ParametreException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ParametreException.VERSION_EN_VIGUEUR);
                    assertThat(e.getStatus().value()).isEqualTo(409);
                });
        assertThat(service.decimalA(SEUIL.cle(), AUJOURDHUI)).isEqualTo(35.0);
    }

    @Test
    void paie_premier_du_mois_obligatoire() {
        assertThatThrownBy(() -> service.programmer(TAUX_PAIE.cle(), 0.06, LocalDate.of(2026, 7, 15), "Nouveau taux légal"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ParametreException.DATE_EFFET_PASSEE));
        service.programmer(TAUX_PAIE.cle(), 0.06, LocalDate.of(2026, 7, 1), "Nouveau taux légal");
        assertThat(service.decimalA(TAUX_PAIE.cle(), LocalDate.of(2026, 7, 1))).isEqualTo(0.06);
    }

    @Test
    void paie_mois_en_cours_accepte_sans_bulletin_valide_refuse_sinon() {
        LocalDate premierDuMois = YearMonth.from(AUJOURDHUI).atDay(1);

        moisVerrouille = true;
        assertThatThrownBy(() -> service.programmer(TAUX_PAIE.cle(), 0.06, premierDuMois, "Taux du mois en cours"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ParametreException.DATE_EFFET_PASSEE));

        moisVerrouille = false;
        service.programmer(TAUX_PAIE.cle(), 0.06, premierDuMois, "Taux du mois en cours");
        assertThat(service.decimalA(TAUX_PAIE.cle(), premierDuMois)).isEqualTo(0.06);

        assertThatThrownBy(() -> service.programmer(TAUX_PAIE.cle(), 0.07, premierDuMois.minusMonths(1), "Mois passé"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ParametreException.DATE_EFFET_PASSEE));
    }

    @Test
    void valeurs_du_module() {
        versionMigree(SEUIL.cle(), 22.0, LocalDate.of(2000, 1, 1));
        Map<String, Object> valeurs = service.valeursDuModule("stock", AUJOURDHUI);
        assertThat(valeurs).containsEntry(SEUIL.cle(), 22.0).containsEntry(DORMANCE.cle(), "P6M")
                .containsEntry(METHODE.cle(), "FIXE").doesNotContainKey(TAUX_PAIE.cle());
        assertThat(Optional.ofNullable(valeurs.get("rien"))).isEmpty();
    }

    @Test
    void lot_seules_les_valeurs_qui_changent_rien_ne_change_422() {
        versionMigree(SEUIL.cle(), 20.0, LocalDate.of(2000, 1, 1));
        LocalDate effet = AUJOURDHUI.plusDays(3);

        assertThat(service.programmerLot(java.util.Map.of(SEUIL.cle(), 20, DORMANCE.cle(), "P3M"), effet,
                "Revue des seuils du trimestre")).extracting(com.example.Pointage_Cleanic.Dto.parametres.VersionParametreDto::cle).containsExactly(DORMANCE.cle());

        assertThatThrownBy(() -> service.programmerLot(java.util.Map.of(SEUIL.cle(), 20.0), effet,
                "Revue des seuils du trimestre"))
                .isInstanceOfSatisfying(ParametreException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ParametreException.PARAMETRE_INVALIDE));
    }

    @Test
    void autre_valeur_deja_programmee_a_la_meme_date_409() {
        LocalDate effet = AUJOURDHUI.plusDays(3);
        service.programmer(SEUIL.cle(), 30, effet, "Alignement sur le budget");

        assertThatThrownBy(() -> service.programmer(SEUIL.cle(), 35, effet, "Seconde valeur même date"))
                .isInstanceOfSatisfying(ParametreException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ParametreException.DOUBLON);
                    assertThat(e.getStatus().value()).isEqualTo(409);
                });
    }

    @Test
    void comparaison_des_valeurs_relues() {
        assertThat(ParametreService.memeValeur(2L, 2)).isTrue();
        assertThat(ParametreService.memeValeur(2.0, 2L)).isTrue();
        assertThat(ParametreService.memeValeur(java.util.List.of(java.util.Map.of("a", 1)),
                java.util.List.of(java.util.Map.of("a", 1L)))).isTrue();
        assertThat(ParametreService.memeValeur("P6M", "P90D")).isFalse();
        assertThat(ParametreService.memeValeur(null, 0)).isFalse();
    }
}
