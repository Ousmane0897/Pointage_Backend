package com.example.Pointage_Cleanic.services.stockv2;

import org.mockito.Spy;
import com.example.Pointage_Cleanic.services.parametres.ParametresDeTest;
import com.example.Pointage_Cleanic.services.parametres.IdentiteEntreprise;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Entreprise;
import com.example.Pointage_Cleanic.Enum.stockv2.ActionWorkflow;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeDestinataire;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeEntree;
import com.example.Pointage_Cleanic.Enum.stockv2.TypeSortie;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.entities.stockv2.BonSortie;
import com.example.Pointage_Cleanic.entities.stockv2.DestinataireBon;
import com.example.Pointage_Cleanic.entities.stockv2.EntreeHistorique;
import com.example.Pointage_Cleanic.entities.stockv2.LigneBon;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Mail de création d'un bon (7.4) : destinataires et contenu. Depuis 1k (D14), le service ne fait
 * plus l'envoi : il construit le courriel et la liste des comptes ; l'envoi, son échec et son nouvel
 * essai sont ceux du canal EMAIL ({@code CanalEmailConsommateur}, {@code PanneSmtpIT}).
 */
@ExtendWith(MockitoExtension.class)
class BonMailNotificationServiceTest {

    private static final String FRONT = "http://localhost:4200";

    @Mock
    private ServiceDroits serviceDroits;

    /** Identité de l'entreprise lue dans les paramètres (D16) : aucune valeur Cleanic dans le gabarit. */
    @Spy
    private IdentiteEntreprise identite = new IdentiteEntreprise(ParametresDeTest.defauts()
            .fixer(Entreprise.RAISON_SOCIALE, "Société Exemple")
            .fixer(Entreprise.SIGNATURE_EQUIPE, "L'équipe Exemple")
            .fixer(Entreprise.EMAIL_SUPPORT, "support@exemple.test")
            .fixer(Entreprise.SITE_WEB, "https://exemple.test")
            .service());

    @InjectMocks
    private BonMailNotificationService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "frontendBaseUrl", FRONT);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    /**
     * Gestionnaire du workflow des bons (VALIDATION sur stock.workflowValidation) : la Direction
     * et l'ancien contrôleur de stock (lot 1 / 1g, avant : rôles SUPERADMIN et CONTROLEUR_STOCK).
     */
    private static DroitsEffectifs gestionnaire(String email) {
        return new DroitsEffectifs("id-" + email, email, TypeCompte.INTERNE, null, email, true, false,
                Map.of("stock.workflowValidation", NiveauDroit.VALIDATION), Set.of(), List.of(), List.of());
    }

    /** Compte actif sans le niveau requis : jamais destinataire. */
    private static DroitsEffectifs magasinier(String email) {
        return new DroitsEffectifs("id-" + email, email, TypeCompte.INTERNE, null, email, true, false,
                Map.of("stock.workflowValidation", NiveauDroit.SAISIE), Set.of(), List.of(), List.of());
    }

    private BonSortie bonSortie() {
        BonSortie bon = BonSortie.builder()
                .id("64f0")
                .reference("BS-20260729-003")
                .type(TypeSortie.DISTRIBUTION_CHANTIER)
                .date(LocalDate.of(2026, 7, 29))
                .siteSourceNom("Dépôt Dakar")
                .destinataire(DestinataireBon.builder()
                        .type(TypeDestinataire.SITE)
                        .siteNom("Chantier Almadies")
                        .build())
                .lignes(List.of(LigneBon.builder().produitId("p1").quantite(2).montant(125000).build()))
                .montantTotal(125000)
                .build();
        bon.getHistorique().add(EntreeHistorique.builder()
                .action(ActionWorkflow.CREATION)
                .auteur("Ousmane Diouf")
                .date(LocalDateTime.now())
                .build());
        return bon;
    }

    private BonEntree bonEntree() {
        BonEntree bon = BonEntree.builder()
                .id("64f1")
                .reference("BE-20260729-001")
                .type(TypeEntree.ACHAT_FOURNISSEUR)
                .date(LocalDate.of(2026, 7, 29))
                .siteDestinationNom("Dépôt Dakar")
                .fournisseur("SENCHIMIE")
                .lignes(List.of(LigneBon.builder().produitId("p1").quantite(10).montant(50000).build()))
                .montantTotal(50000)
                .build();
        bon.getHistorique().add(EntreeHistorique.builder()
                .action(ActionWorkflow.CREATION)
                .auteur("Ousmane Diouf")
                .date(LocalDateTime.now())
                .build());
        return bon;
    }

    // ------------------------------------------------------------------
    // Destinataires
    // ------------------------------------------------------------------

    @Test
    void lesDestinatairesSontLesGestionnairesDuWorkflow() {
        when(serviceDroits.comptesActifs()).thenReturn(List.of(gestionnaire("boss@cleanic.sn"), gestionnaire("ctrl1@cleanic.sn"),
                gestionnaire("ctrl2@cleanic.sn"), magasinier("magasinier@cleanic.sn")));

        assertThat(service.gestionnaires())
                .containsExactlyInAnyOrder("id-boss@cleanic.sn", "id-ctrl1@cleanic.sn", "id-ctrl2@cleanic.sn");
    }

    @Test
    void aucunGestionnaireAucunDestinataire() {
        when(serviceDroits.comptesActifs()).thenReturn(List.of(magasinier("magasinier@cleanic.sn")));

        assertThat(service.gestionnaires()).isEmpty();
    }

    // ------------------------------------------------------------------
    // Contenu
    // ------------------------------------------------------------------

    @Test
    void leGabaritPorteLIdentiteLueDansLesParametres() {
        assertThat(service.courrielCreationSortie(bonSortie()).getCorpsHtml())
                .contains("L&#39;équipe Exemple", "support@exemple.test", "<a href=\"https://exemple.test\"", "dans PointIC")
                .doesNotContainIgnoringCase("cleanic");
    }

    @Test
    void corpsSortieContientLeRecapitulatifEtLeLien() {
        Notification.Courriel c = service.courrielCreationSortie(bonSortie());

        assertThat(c.getSujet()).isEqualTo("Nouveau bon de sortie BS-20260729-003");
        assertThat(c.getCorpsHtml())
                .contains("BS-20260729-003")
                .contains("Dépôt Dakar")
                .contains("Chantier Almadies")
                .contains("125\u00A0000\u00A0FCFA")
                .contains("Ousmane Diouf")
                .contains("Distribution chantier")
                .contains(FRONT + "/admin/stock-v2/controle-mouvements/bons-sortie/64f0");
    }

    @Test
    void corpsEntreeContientFournisseurEtLienEntree() {
        Notification.Courriel c = service.courrielCreationEntree(bonEntree());

        assertThat(c.getSujet()).isEqualTo("Nouveau bon d'entrée BE-20260729-001");
        assertThat(c.getCorpsHtml())
                .contains("SENCHIMIE")
                .contains("50\u00A0000\u00A0FCFA")
                .contains(FRONT + "/admin/stock-v2/controle-mouvements/bons-entree/64f1");
    }

    @Test
    void ometLeLienSiUrlFrontNonConfiguree() {
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "");

        assertThat(service.courrielCreationSortie(bonSortie()).getCorpsHtml())
                .doesNotContain("Ouvrir le bon")
                .contains("BS-20260729-003");
    }

    @Test
    void echappeLeHtmlDesValeursMetier() {
        BonEntree bon = bonEntree();
        bon.setFournisseur("<script>alert(1)</script>");

        assertThat(service.courrielCreationEntree(bon).getCorpsHtml())
                .doesNotContain("<script>")
                .contains("&lt;script&gt;");
    }
}
