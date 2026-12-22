package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.ParametresPaie;
import com.example.Pointage_Cleanic.entities.rh.ModePaiement;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import com.example.Pointage_Cleanic.Enum.rh.TypePaiement;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import java.time.LocalDate;
import com.example.Pointage_Cleanic.Enum.rh.RegimeIpres;
import com.example.Pointage_Cleanic.repositories.rh.CategorieProfessionnelleRepository;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.repositories.rh.HeureSupplementaireRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests d'orchestration du bulletin : la grille est résolue par le {@code categorieCode} de la
 * requête (rattachement manuel), sa version en vigueur au 1er du mois de paie est appliquée et
 * figée ({@code grilleDateEffet}, lot 1 / 1f) ; n° IPRES, n° CSS et mode de paiement viennent de
 * l'employé, les n° de l'employeur des paramètres {@code entreprise.*} au mois de paie (Q15).
 */
class CalculPaieOrchestrerTest {

    private DossierEmployeRepository dossierEmployeRepository;
    private CategorieProfessionnelleRepository categorieProfessionnelleRepository;
    private ParametresPaieService parametresPaieService;
    private HeureSupplementaireRepository heureSupplementaireRepository;
    private RecapitulatifMensuelService recapitulatifMensuelService;
    private ParametreService parametreService;
    private CalculPaieService service;

    @BeforeEach
    void setup() {
        dossierEmployeRepository = mock(DossierEmployeRepository.class);
        categorieProfessionnelleRepository = mock(CategorieProfessionnelleRepository.class);
        parametresPaieService = mock(ParametresPaieService.class);
        heureSupplementaireRepository = mock(HeureSupplementaireRepository.class);
        recapitulatifMensuelService = mock(RecapitulatifMensuelService.class);
        parametreService = mock(ParametreService.class);
        when(parametreService.texteA(DefinitionsParametres.Entreprise.NUMERO_IPRES_EMPLOYEUR, LocalDate.of(2026, 4, 1)))
                .thenReturn("IPRES-EMPLOYEUR");
        when(parametreService.texteA(DefinitionsParametres.Entreprise.NUMERO_CSS_EMPLOYEUR, LocalDate.of(2026, 4, 1)))
                .thenReturn("CSS-EMPLOYEUR");

        service = new CalculPaieService(
                dossierEmployeRepository, categorieProfessionnelleRepository,
                parametresPaieService, heureSupplementaireRepository, recapitulatifMensuelService, parametreService);

        when(dossierEmployeRepository.findById("emp1")).thenReturn(Optional.of(
                DossierEmploye.builder().id("emp1").matricule("M001")
                        .nom("Diop").prenom("Awa").departement("Exploitation").poste("Agent")
                        .numeroIpres("IPRES-AWA").numeroCss("CSS-AWA")
                        .modePaiement(ModePaiement.builder().type(TypePaiement.VIREMENT)
                                .compte("SN0123456789").banque("CBAO").build())
                        .build()));

        when(categorieProfessionnelleRepository.findByCode("CADRE")).thenReturn(Optional.of(
                CategorieProfessionnelle.builder()
                        .code("CADRE").regimeIpres(RegimeIpres.REGIME_GENERAL).actif(true)
                        .versions(new java.util.ArrayList<>(List.of(
                                VersionGrille.builder().numero(1).dateEffet(LocalDate.of(2000, 1, 1)).salaireBase(250_000L).build(),
                                VersionGrille.builder().numero(2).dateEffet(LocalDate.of(2026, 4, 1)).salaireBase(300_000L).build(),
                                VersionGrille.builder().numero(3).dateEffet(LocalDate.of(2026, 5, 1)).salaireBase(999_000L).build(),
                                VersionGrille.builder().numero(4).dateEffet(LocalDate.of(2026, 4, 1)).salaireBase(1L)
                                        .annulee(true).build())))
                        .build()));

        // Lot 1 / 1c : les taux sont lus sur la période du bulletin (avril 2026).
        when(parametresPaieService.pourPeriode(java.time.YearMonth.of(2026, 4))).thenReturn(ParametresPaie.builder()
                .tauxIpresGeneralSalarie(0.056).tauxIpresGeneralEmployeur(0.084)
                .plafondIpresGeneral(432_000L)
                .tauxIpresComplementaireSalarie(0.024).tauxIpresComplementaireEmployeur(0.036)
                .plafondIpresComplementaire(1_296_000L)
                .tauxCssPrestationsFamilialesEmployeur(0.07).plafondCss(63_000L).tauxAtMpDefaut(0.01)
                .montantTrimfMensuel(900L).joursOuvrablesStandardMois(22)
                .baremeIr(List.of()).build());

        when(recapitulatifMensuelService.getRecapitulatif(4, 2026, "")).thenReturn(List.of(
                RecapitulatifMensuelService.LigneRecapDto.builder()
                        .employeId("emp1").matricule("M001").nomComplet("Awa Diop")
                        .joursOuvrables(22).joursPresents(22).joursAbsents(0).joursConge(0)
                        .totalHeuresSup(0).build()));

        when(heureSupplementaireRepository.findByEmployeIdAndDateBetween(eq("emp1"), any(), any()))
                .thenReturn(List.of());
    }

    @Test
    void orchestrer_applique_la_version_du_mois_et_les_infos_de_l_employe() {
        BulletinPaie bulletin = service.orchestrer("emp1", "CADRE", 4, 2026);

        assertThat(bulletin.getCategorieCode()).isEqualTo("CADRE");
        assertThat(bulletin.getGrilleDateEffet()).as("version d'avril, l'annulée ignorée").isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(bulletin.getLignes().get(0).getBase()).isEqualTo(300_000L);
        assertThat(bulletin.getNumeroIpres()).isEqualTo("IPRES-AWA");
        assertThat(bulletin.getNumeroCss()).isEqualTo("CSS-AWA");
        assertThat(bulletin.getModePaiement()).isEqualTo("VIREMENT");
        assertThat(bulletin.getRib()).isEqualTo("SN0123456789");
        assertThat(bulletin.getBanque()).isEqualTo("CBAO");
        assertThat(bulletin.getNumeroIpresEmployeur()).isEqualTo("IPRES-EMPLOYEUR");
        assertThat(bulletin.getNumeroCssEmployeur()).isEqualTo("CSS-EMPLOYEUR");
        // Identité toujours issue de l'employé (DossierEmploye).
        assertThat(bulletin.getMatricule()).isEqualTo("M001");
        assertThat(bulletin.getDepartement()).isEqualTo("Exploitation");
    }

    @Test
    void orchestrer_sans_version_au_mois_leve_exception() {
        when(categorieProfessionnelleRepository.findByCode("NEUVE")).thenReturn(Optional.of(
                CategorieProfessionnelle.builder().code("NEUVE").actif(true).versions(new java.util.ArrayList<>(List.of(
                        VersionGrille.builder().numero(1).dateEffet(LocalDate.of(2026, 5, 1)).salaireBase(1L).build())))
                        .build()));
        assertThatThrownBy(() -> service.orchestrer("emp1", "NEUVE", 4, 2026))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Aucune version");
    }

    @Test
    void orchestrer_sans_grille_leve_exception() {
        assertThatThrownBy(() -> service.orchestrer("emp1", "  ", 4, 2026))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("grille salariale");
    }
}
