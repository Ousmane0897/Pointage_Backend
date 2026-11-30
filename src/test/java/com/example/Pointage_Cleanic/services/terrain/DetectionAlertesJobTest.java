package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Enum.terrain.NiveauEscalade;
import com.example.Pointage_Cleanic.Enum.terrain.StatutAlerte;
import com.example.Pointage_Cleanic.Enum.terrain.TypeAlerteTerrain;
import com.example.Pointage_Cleanic.entities.terrain.AffectationAgent;
import com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain;
import com.example.Pointage_Cleanic.entities.terrain.ParametresEscalade;
import com.example.Pointage_Cleanic.repositories.terrain.AffectationAgentRepository;
import com.example.Pointage_Cleanic.repositories.terrain.AlerteTerrainRepository;
import com.example.Pointage_Cleanic.repositories.terrain.PointageTerrainRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Détection planifiée des alertes Terrain (premiers tests de {@link DetectionAlertesJob}, lot 1 /
 * 1c) : les délais sont lus dans les paramètres datés, à la date de détection, et décident du
 * retard, de l'absence et de l'escalade.
 */
class DetectionAlertesJobTest {

    private AffectationAgentRepository affectations;
    private PointageTerrainRepository pointages;
    private AlerteTerrainRepository alertes;
    private AlerteService alerteService;
    private DetectionAlertesJob job;

    @BeforeEach
    void preparer() {
        affectations = mock(AffectationAgentRepository.class);
        pointages = mock(PointageTerrainRepository.class);
        alertes = mock(AlerteTerrainRepository.class);
        alerteService = mock(AlerteService.class);
        job = new DetectionAlertesJob(affectations, pointages, alertes, alerteService);
        when(alerteService.parametresA(any())).thenReturn(ParametresEscalade.builder()
                .delaiRetardMinutes(10).delaiAbsenceMinutes(45)
                .delaiEscaladeNiveau1Minutes(30).delaiEscaladeNiveau2Minutes(120).build());
        when(pointages.findByEmployeIdAndDatePointageBetween(anyString(), any(), any())).thenReturn(List.of());
        when(alertes.findByTypeAndEmployeIdAndAffectationId(any(), anyString(), anyString())).thenReturn(List.of());
        when(alertes.findByStatutIn(anyList())).thenReturn(List.of());
    }

    private AffectationAgent creneauDebuteIlYA(long minutes) {
        AffectationAgent a = new AffectationAgent();
        a.setId("aff-" + minutes);
        a.setEmployeId("emp-1");
        a.setDateDebut(LocalDateTime.now().minusMinutes(minutes));
        a.setDateFin(LocalDateTime.now().plusHours(4));
        return a;
    }

    @Test
    void les_delais_sont_lus_a_la_date_de_detection() {
        when(affectations.findByStatutInAndDateFinGreaterThanEqualAndDateDebutLessThanEqual(anyList(), any(), any()))
                .thenReturn(List.of());

        job.detecter();

        ArgumentCaptor<LocalDate> date = ArgumentCaptor.forClass(LocalDate.class);
        verify(alerteService).parametresA(date.capture());
        assertThat(date.getValue()).isEqualTo(LocalDate.now());
    }

    @Test
    void retard_au_dela_du_delai_parametre_absence_au_dela_du_second() {
        when(affectations.findByStatutInAndDateFinGreaterThanEqualAndDateDebutLessThanEqual(anyList(), any(), any()))
                .thenReturn(List.of(creneauDebuteIlYA(5), creneauDebuteIlYA(20), creneauDebuteIlYA(50)));

        job.detecter();

        verify(alerteService, never()).creerAlerte(any(), any(), any(), any(), any(), any(), eq("aff-5"), any(), any());
        verify(alerteService).creerAlerte(eq(TypeAlerteTerrain.RETARD), any(), any(), any(), any(), any(),
                eq("aff-20"), any(), any());
        verify(alerteService).creerAlerte(eq(TypeAlerteTerrain.ABSENCE), any(), any(), any(), any(), any(),
                eq("aff-50"), any(), any());
    }

    @Test
    void escalade_au_niveau_1_apres_le_delai_parametre() {
        when(affectations.findByStatutInAndDateFinGreaterThanEqualAndDateDebutLessThanEqual(anyList(), any(), any()))
                .thenReturn(List.of());
        AlerteTerrain recente = AlerteTerrain.builder().id("a1").niveauActuel(NiveauEscalade.SUPERVISEUR)
                .statut(StatutAlerte.OUVERTE).dateDetection(LocalDateTime.now().minusMinutes(20)).build();
        AlerteTerrain ancienne = AlerteTerrain.builder().id("a2").niveauActuel(NiveauEscalade.SUPERVISEUR)
                .statut(StatutAlerte.OUVERTE).dateDetection(LocalDateTime.now().minusMinutes(31)).build();
        when(alertes.findByStatutIn(anyList())).thenReturn(List.of(recente, ancienne));

        job.detecter();

        verify(alerteService, never()).escaladeAuNiveauSuivant(eq(recente), anyString());
        verify(alerteService).escaladeAuNiveauSuivant(eq(ancienne), anyString());
    }
}
