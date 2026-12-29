package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.NotificationStockDto;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.services.notifications.ProductionNotifications;
import com.example.Pointage_Cleanic.services.notifications.TypesNotification;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.entities.stockv2.BonSortie;
import com.example.Pointage_Cleanic.repositories.stockv2.BonEntreeRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.BonSortieRepository;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.pieces.TraceurPieces;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Consommateurs des événements de bons (lot 1 / 1b, D5) : la diffusion WebSocket garde les mêmes
 * types qu'avant 1b ; depuis 1k (D14), la création (e-mail), la soumission et les décisions donnent
 * des notifications persistées ({@link NotificationsBonsPersistees}).
 */
class ConsommateursBonsTest {

    private final StockNotificationService notifications = mock(StockNotificationService.class);
    private final NotificationsBonsConsommateur consommateur = new NotificationsBonsConsommateur(notifications);

    private static EvenementDomaine evt(String type, String agregatType, String motif) {
        Map<String, Object> payload = new HashMap<>();
        payload.put(TraceurPieces.LIBELLE_NUMERO, "BS-2026-0007");
        payload.put(TraceurPieces.MOTIF, motif);
        return EvenementDomaine.builder().id("e1").type(type).agregatType(agregatType).agregatId("bon-1")
                .payload(payload).build();
    }

    @Test
    void soumission_diffusee_sans_ciblage_stomp() {
        consommateur.traiter(evt(TypesEvenement.PIECE_SOUMISE, "BS", null));

        ArgumentCaptor<NotificationStockDto> dto = ArgumentCaptor.forClass(NotificationStockDto.class);
        verify(notifications).diffuser(dto.capture());
        assertThat(dto.getValue().getType()).isEqualTo("BON_SOUMIS");
        assertThat(dto.getValue().getSens()).isEqualTo("SORTIE");
        assertThat(dto.getValue().getBonId()).isEqualTo("bon-1");
        assertThat(dto.getValue().getReference()).isEqualTo("BS-2026-0007");
    }

    @Test
    void validation_donne_bon_valide_puis_bon_effectif() {
        consommateur.traiter(evt(TypesEvenement.PIECE_VALIDEE, "BE", null));

        ArgumentCaptor<NotificationStockDto> dto = ArgumentCaptor.forClass(NotificationStockDto.class);
        verify(notifications, times(2)).diffuser(dto.capture());
        assertThat(dto.getAllValues()).extracting(NotificationStockDto::getType)
                .containsExactly("BON_VALIDE", "BON_EFFECTIF");
        assertThat(dto.getAllValues()).allSatisfy(d -> assertThat(d.getSens()).isEqualTo("ENTREE"));
    }

    @Test
    void refus_reprise_et_annulation_notifies_avec_motif() {
        consommateur.traiter(evt(TypesEvenement.PIECE_REFUSEE, "BS", "quantité erronée"));
        consommateur.traiter(evt(TypesEvenement.PIECE_REPRISE, "BS", null));
        consommateur.traiter(evt(TypesEvenement.PIECE_ANNULEE, "BS", "erreur de saisie"));

        ArgumentCaptor<NotificationStockDto> dto = ArgumentCaptor.forClass(NotificationStockDto.class);
        verify(notifications, times(3)).diffuser(dto.capture());
        List<NotificationStockDto> envoyees = dto.getAllValues();
        assertThat(envoyees).extracting(NotificationStockDto::getType)
                .containsExactly("BON_REFUSE", "BON_REPRIS", "BON_ANNULE");
        assertThat(envoyees.get(0).getMessage()).contains("quantité erronée");
        assertThat(envoyees.get(2).getMessage()).contains("erreur de saisie");
    }

    @Test
    void pieces_d_autres_modules_ignorees() {
        consommateur.traiter(evt(TypesEvenement.PIECE_VALIDEE, "INV", null));
        verify(notifications, never()).diffuser(any());
    }

    @Test
    void creation_soumission_et_decisions_deviennent_des_notifications_persistees() {
        BonMailNotificationService mail = mock(BonMailNotificationService.class);
        BonEntreeRepository entrees = mock(BonEntreeRepository.class);
        BonSortieRepository sorties = mock(BonSortieRepository.class);
        ProductionNotifications production = mock(ProductionNotifications.class);
        BonEntree be = BonEntree.builder().id("bon-1").creeParId("createur").build();
        when(entrees.findById("bon-1")).thenReturn(Optional.of(be));
        when(mail.gestionnaires()).thenReturn(new java.util.LinkedHashSet<>(List.of("dir", "valideur")));
        Notification.Courriel courriel = new Notification.Courriel("Nouveau bon", "<p>corps</p>");
        when(mail.courrielCreationEntree(be)).thenReturn(courriel);
        NotificationsBonsPersistees c = new NotificationsBonsPersistees(production, mail, entrees, sorties);
        assertThat(c.effetsExternes()).isFalse();

        c.traiter(evt(TypesEvenement.PIECE_CREEE, "BE", null));
        EvenementDomaine soumise = evt(TypesEvenement.PIECE_SOUMISE, "BE", null);
        soumise.setAuteurCompteId("valideur");
        c.traiter(soumise);
        EvenementDomaine refusee = evt(TypesEvenement.PIECE_REFUSEE, "BE", "quantité erronée");
        refusee.setAuteurCompteId("dir");
        c.traiter(refusee);
        EvenementDomaine reprise = evt(TypesEvenement.PIECE_REPRISE, "BE", null);
        reprise.setAuteurCompteId("createur");
        c.traiter(reprise); // le créateur reprend son propre bon : rien

        ArgumentCaptor<ProductionNotifications.Demande> d = ArgumentCaptor.forClass(ProductionNotifications.Demande.class);
        verify(production, times(3)).notifier(any(), d.capture());
        List<ProductionNotifications.Demande> demandes = d.getAllValues();
        assertThat(demandes).extracting(ProductionNotifications.Demande::type)
                .containsExactly(TypesNotification.BON_CREE, TypesNotification.BON_SOUMIS, TypesNotification.BON_REFUSE);
        assertThat(demandes.get(0).courriel()).isSameAs(courriel);
        assertThat(demandes.get(0).destinataires()).containsExactlyInAnyOrder("dir", "valideur");
        assertThat(demandes.get(1).destinataires()).containsExactly("dir");
        assertThat(demandes.get(2).destinataires()).containsExactly("createur");
        assertThat(demandes.get(2).message()).contains("quantité erronée");
        assertThat(demandes.get(2).lien()).isEqualTo("/admin/stock-v2/controle-mouvements/bons-entree/bon-1");
    }
}
