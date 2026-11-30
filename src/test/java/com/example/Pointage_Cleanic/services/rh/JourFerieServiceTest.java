package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rh.JourFerieDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.entities.rh.JourFerie;
import com.example.Pointage_Cleanic.exception.CongeAccesRefuseException;
import com.example.Pointage_Cleanic.exception.JourFerieConflitException;
import com.example.Pointage_Cleanic.repositories.rh.JourFerieRepository;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * Référentiel des jours fériés — habilitations, unicité de la date, duplication d'année et
 * annulation tracée (lot 1 / 1c : un férié ne se supprime plus).
 *
 * <p>Dates figées : 2026 n'est pas bissextile, 2028 l'est.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JourFerieServiceTest {

    @Mock private JourFerieRepository repository;
    @Mock private CongeIdentiteService identite;
    @Mock private CurrentUserProvider currentUserProvider;
    @Mock private ExecuteurTransactionnel executeur;
    @Mock private JournalAudit journal;

    @InjectMocks private JourFerieService service;

    private static final LocalDate PREMIER_MAI_2026 = LocalDate.of(2026, 5, 1);

    @BeforeEach
    void rhParDefaut() {
        when(identite.estRh()).thenReturn(true);
        when(identite.estSuperAdmin()).thenReturn(false);
        when(repository.save(any(JourFerie.class))).thenAnswer(i -> i.getArgument(0));
        when(repository.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));
        when(repository.findByDate(any())).thenReturn(Optional.empty());
        when(executeur.executer(any(Supplier.class))).thenAnswer(i -> ((Supplier<?>) i.getArgument(0)).get());
        when(currentUserProvider.currentUserNom()).thenReturn("Responsable RH");
    }

    private static JourFerie annule(JourFerie f) {
        f.setAnnule(true);
        f.setAnnulation(JourFerie.Annulation.builder().motif("Saisi par erreur").build());
        return f;
    }

    private static JourFerieDto dto(LocalDate date, String libelle) {
        return JourFerieDto.builder().date(date).libelle(libelle).build();
    }

    private static JourFerie entity(LocalDate date, String libelle, boolean recurrent) {
        return JourFerie.builder()
                .id(date.toString())
                .date(date)
                .libelle(libelle)
                .chome(true)
                .recurrent(recurrent)
                .build();
    }

    // --- Habilitations ------------------------------------------------------

    @Test
    void un_profil_sans_droit_ne_peut_pas_creer_de_ferie() {
        when(identite.estRh()).thenReturn(false);

        assertThatThrownBy(() -> service.creer(dto(PREMIER_MAI_2026, "Fête du Travail")))
                .isInstanceOf(CongeAccesRefuseException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void le_super_admin_peut_creer_un_ferie() {
        when(identite.estRh()).thenReturn(false);
        when(identite.estSuperAdmin()).thenReturn(true);

        assertThat(service.creer(dto(PREMIER_MAI_2026, "Fête du Travail"))).isNotNull();
    }

    @Test
    void la_lecture_n_exige_aucun_role() {
        when(identite.estRh()).thenReturn(false);
        when(repository.findByDateBetween(any(), any()))
                .thenReturn(List.of(entity(PREMIER_MAI_2026, "Fête du Travail", true)));

        // Le calcul des soldes et du récapitulatif en dépend, y compris pour un simple agent.
        assertThat(service.getParAnnee(2026)).hasSize(1);
        assertThat(service.datesFeriees(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
                .containsExactly(PREMIER_MAI_2026);
    }

    // --- Unicité de la date -------------------------------------------------

    @Test
    void deux_feries_ne_peuvent_pas_partager_la_meme_date() {
        when(repository.findByDate(PREMIER_MAI_2026))
                .thenReturn(Optional.of(entity(PREMIER_MAI_2026, "Fête du Travail", true)));

        assertThatThrownBy(() -> service.creer(dto(PREMIER_MAI_2026, "Doublon")))
                .isInstanceOf(JourFerieConflitException.class);
    }

    @Test
    void reenregistrer_un_ferie_sans_changer_sa_date_ne_se_heurte_pas_a_lui_meme() {
        JourFerie existant = entity(PREMIER_MAI_2026, "Fête du Travail", true);
        when(repository.findById("x")).thenReturn(java.util.Optional.of(existant));
        when(repository.existsByDate(PREMIER_MAI_2026)).thenReturn(true);

        JourFerieDto modifie = service.modifier("x", dto(PREMIER_MAI_2026, "Fête du travail"));

        assertThat(modifie.getLibelle()).isEqualTo("Fête du travail");
    }

    // --- Défauts serveur ----------------------------------------------------

    @Test
    void un_ferie_cree_sans_drapeau_est_chome_et_non_recurrent() {
        service.creer(dto(PREMIER_MAI_2026, "Fête du Travail"));

        ArgumentCaptor<JourFerie> captor = ArgumentCaptor.forClass(JourFerie.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getChome()).isTrue();
        assertThat(captor.getValue().getRecurrent()).isFalse();
    }

    // --- Duplication d'année ------------------------------------------------

    @Test
    void la_duplication_ne_reporte_que_les_feries_a_date_fixe() {
        when(repository.findByDateBetween(any(), any())).thenReturn(List.of(
                entity(PREMIER_MAI_2026, "Fête du Travail", true),
                entity(LocalDate.of(2026, 3, 20), "Korité", false)));

        List<JourFerieDto> crees = service.dupliquerAnnee(2026, 2027);

        // La Korité recule d'environ onze jours chaque année : la reporter au 20/03/2027
        // produirait une fausse date que personne ne recouperait.
        assertThat(crees).extracting(JourFerieDto::getDate)
                .containsExactly(LocalDate.of(2027, 5, 1));
    }

    @Test
    void la_duplication_est_idempotente() {
        when(repository.findByDateBetween(any(), any()))
                .thenReturn(List.of(entity(PREMIER_MAI_2026, "Fête du Travail", true)));
        when(repository.existsByDate(LocalDate.of(2027, 5, 1))).thenReturn(true);

        // Relancer la duplication ne doit ni dupliquer, ni écraser une correction RH.
        assertThat(service.dupliquerAnnee(2026, 2027)).isEmpty();
    }

    @Test
    void le_29_fevrier_est_saute_plutot_que_reporte_au_1er_mars() {
        when(repository.findByDateBetween(any(), any()))
                .thenReturn(List.of(entity(LocalDate.of(2028, 2, 29), "Jour bissextile", true)));

        assertThat(service.dupliquerAnnee(2028, 2029)).isEmpty();
    }

    @Test
    void dupliquer_une_annee_sur_elle_meme_est_refuse() {
        assertThatThrownBy(() -> service.dupliquerAnnee(2026, 2026))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // --- Lecture pour le calcul ---------------------------------------------

    @Test
    void une_periode_inversee_ou_incomplete_ne_declenche_aucune_lecture() {
        assertThat(service.datesFeriees(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 1, 1))).isEmpty();
        assertThat(service.datesFeriees(null, PREMIER_MAI_2026)).isEmpty();
        verify(repository, never()).findByDateBetween(any(), any());
    }

    // --- Annulation tracée (lot 1 / 1c) ---------------------------------------

    @Test
    void annuler_garde_le_ferie_avec_sa_trace_et_l_audit() {
        when(repository.findById("x")).thenReturn(Optional.of(entity(PREMIER_MAI_2026, "Fête du Travail", true)));

        JourFerieDto dto = service.annuler("x", "  Saisi sur la mauvaise année  ");

        assertThat(dto.isAnnule()).isTrue();
        assertThat(dto.getMotifAnnulation()).isEqualTo("Saisi sur la mauvaise année");
        assertThat(dto.getAnnuleParNom()).isEqualTo("Responsable RH");
        verify(repository, never()).deleteById(any());
        verify(journal).enregistrer(eq(ActionAudit.ANNULATION), eq("JOUR_FERIE"), eq("2026-05-01"),
                eq("2026-05-01"), any(), any(), eq("Saisi sur la mauvaise année"));
    }

    @Test
    void annuler_exige_un_motif_de_dix_caracteres() {
        assertThatThrownBy(() -> service.annuler("x", "erreur"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void annuler_un_ferie_deja_annule_est_un_conflit() {
        when(repository.findById("x"))
                .thenReturn(Optional.of(annule(entity(PREMIER_MAI_2026, "Fête du Travail", true))));

        assertThatThrownBy(() -> service.annuler("x", "Deuxième annulation"))
                .isInstanceOf(JourFerieConflitException.class);
    }

    @Test
    void un_profil_sans_droit_ne_peut_pas_annuler() {
        when(identite.estRh()).thenReturn(false);

        assertThatThrownBy(() -> service.annuler("x", "Saisi par erreur"))
                .isInstanceOf(CongeAccesRefuseException.class);
    }

    @Test
    void un_ferie_annule_sort_des_calculs_mais_reste_affiche() {
        when(repository.findByDateBetween(any(), any())).thenReturn(List.of(
                annule(entity(PREMIER_MAI_2026, "Fête du Travail", true)),
                entity(LocalDate.of(2026, 4, 4), "Fête de l'Indépendance", true)));

        assertThat(service.datesFeriees(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
                .containsExactly(LocalDate.of(2026, 4, 4));
        assertThat(service.getParAnnee(2026)).extracting(JourFerieDto::isAnnule).containsExactly(false, true);
        assertThat(service.dupliquerAnnee(2026, 2027)).extracting(JourFerieDto::getDate)
                .containsExactly(LocalDate.of(2027, 4, 4));
    }

    @Test
    void recreer_a_la_date_d_un_ferie_annule_le_reactive() {
        JourFerie existant = annule(entity(PREMIER_MAI_2026, "Fête du Travail", true));
        when(repository.findByDate(PREMIER_MAI_2026)).thenReturn(Optional.of(existant));

        JourFerieDto dto = service.creer(dto(PREMIER_MAI_2026, "Fête du Travail"));

        assertThat(dto.getId()).isEqualTo("2026-05-01");
        assertThat(dto.isAnnule()).isFalse();
        assertThat(existant.getAnnulation()).isNull();
        verify(journal).enregistrer(eq(ActionAudit.REPRISE), eq("JOUR_FERIE"), eq("2026-05-01"), any(), any(),
                any(), any());
    }

    @Test
    void un_ferie_annule_ne_se_modifie_pas() {
        when(repository.findById("x"))
                .thenReturn(Optional.of(annule(entity(PREMIER_MAI_2026, "Fête du Travail", true))));

        assertThatThrownBy(() -> service.modifier("x", dto(PREMIER_MAI_2026, "Autre libellé")))
                .isInstanceOf(JourFerieConflitException.class);
    }
}
