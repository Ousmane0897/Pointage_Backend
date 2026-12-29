package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Enum.pieces.TypePiece;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.entities.stockv2.BonEntree;
import com.example.Pointage_Cleanic.entities.stockv2.BonSortie;
import com.example.Pointage_Cleanic.repositories.stockv2.BonEntreeRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.BonSortieRepository;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.notifications.ProductionNotifications;
import com.example.Pointage_Cleanic.services.notifications.ProductionNotifications.Demande;
import com.example.Pointage_Cleanic.services.notifications.TypesNotification;
import com.example.Pointage_Cleanic.services.pieces.TraceurPieces;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Notifications persistées des bons de stock (lot 1 / 1k, D14), consommateur <b>transactionnel</b>.
 * <ul>
 *   <li>création ({@code BON_CREE}, canal EMAIL par défaut) : les gestionnaires du workflow, avec le
 *       courriel récapitulatif de 7.4 (remplace {@code MailCreationBonConsommateur}) ;</li>
 *   <li>soumission ({@code BON_SOUMIS}) : les gestionnaires du workflow (VALIDATION sur
 *       {@code stock.workflowValidation}), sauf l'auteur de la soumission ;</li>
 *   <li>validation, refus, reprise, annulation : le créateur du bon, sauf s'il en est l'auteur.</li>
 * </ul>
 * La diffusion {@code /topic/stock-validations} reste à {@link NotificationsBonsConsommateur}.
 */
@Component
@RequiredArgsConstructor
public class NotificationsBonsPersistees implements ConsommateurEvenement {

    public static final String NOM = "notifications-bons-persistees";

    private static final Set<String> TYPES = Set.of(TypesEvenement.PIECE_CREEE, TypesEvenement.PIECE_SOUMISE,
            TypesEvenement.PIECE_VALIDEE, TypesEvenement.PIECE_REFUSEE, TypesEvenement.PIECE_REPRISE,
            TypesEvenement.PIECE_ANNULEE);

    private final ProductionNotifications production;
    private final BonMailNotificationService courriels;
    private final BonEntreeRepository bonEntreeRepository;
    private final BonSortieRepository bonSortieRepository;

    @Override
    public String nom() {
        return NOM;
    }

    @Override
    public Set<String> types() {
        return TYPES;
    }

    @Override
    public void traiter(EvenementDomaine evt) {
        boolean entree = TypePiece.BE.name().equals(evt.getAgregatType());
        if (!entree && !TypePiece.BS.name().equals(evt.getAgregatType())) {
            return;
        }
        BonEntree be = entree ? bonEntreeRepository.findById(evt.getAgregatId()).orElse(null) : null;
        BonSortie bs = entree ? null : bonSortieRepository.findById(evt.getAgregatId()).orElse(null);
        if (be == null && bs == null) {
            return;
        }
        String createur = entree ? be.getCreeParId() : bs.getCreeParId();
        String libelle = entree ? "Bon d'entrée" : "Bon de sortie";
        String reference = (String) evt.getPayload().get(TraceurPieces.LIBELLE_NUMERO);
        String motif = (String) evt.getPayload().get(TraceurPieces.MOTIF);
        String bon = "Le bon " + reference;
        String lien = "/admin/stock-v2/controle-mouvements/" + (entree ? "bons-entree/" : "bons-sortie/") + evt.getAgregatId();
        Notification.Objet objet = new Notification.Objet(evt.getAgregatType(), evt.getAgregatId());
        String auteur = evt.getAuteurCompteId();

        switch (evt.getType()) {
            case TypesEvenement.PIECE_CREEE -> production.notifier(evt, new Demande(TypesNotification.BON_CREE,
                    courriels.gestionnaires(), libelle + " créé", bon + " vient d'être créé.", lien, objet,
                    entree ? courriels.courrielCreationEntree(be) : courriels.courrielCreationSortie(bs)));
            case TypesEvenement.PIECE_SOUMISE -> production.notifier(evt, new Demande(TypesNotification.BON_SOUMIS,
                    sauf(courriels.gestionnaires(), auteur), libelle + " soumis", bon + " attend validation.",
                    lien, objet, null));
            case TypesEvenement.PIECE_VALIDEE -> auCreateur(evt, TypesNotification.BON_VALIDE, createur, auteur,
                    libelle + " validé", bon + " a été validé : stock mouvementé.", lien, objet);
            case TypesEvenement.PIECE_REFUSEE -> auCreateur(evt, TypesNotification.BON_REFUSE, createur, auteur,
                    libelle + " refusé", bon + " a été refusé : " + motif, lien, objet);
            case TypesEvenement.PIECE_REPRISE -> auCreateur(evt, TypesNotification.BON_REPRIS, createur, auteur,
                    libelle + " repris", bon + " est repassé en brouillon pour correction.", lien, objet);
            case TypesEvenement.PIECE_ANNULEE -> auCreateur(evt, TypesNotification.BON_ANNULE, createur, auteur,
                    libelle + " annulé", bon + " a été annulé : " + motif, lien, objet);
            default -> {
                // type non notifié
            }
        }
    }

    private void auCreateur(EvenementDomaine evt, String type, String createur, String auteur, String titre,
                            String message, String lien, Notification.Objet objet) {
        if (createur == null || Objects.equals(createur, auteur)) {
            return;
        }
        production.notifier(evt, new Demande(type, List.of(createur), titre, message, lien, objet, null));
    }

    private static List<String> sauf(Set<String> ids, String auteur) {
        return ids.stream().filter(id -> !Objects.equals(id, auteur)).toList();
    }
}
