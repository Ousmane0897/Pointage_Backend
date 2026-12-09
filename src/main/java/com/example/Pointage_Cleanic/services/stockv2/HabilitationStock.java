package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.exception.StockAccesRefuseException;
import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Habilitations du module Stock v2 : contrôles faits dans les services, en plus du
 * {@code @PreAuthorize} des routes (qui déclare le même niveau). Réécrit en 1g sur les niveaux de
 * droits de D9 (avant : rôles {@code SUPERADMIN} et {@code CONTROLEUR_STOCK}).
 *
 * <ul>
 *   <li>valider ou refuser un bon : VALIDATION sur {@code stock.bonsEntree} / {@code stock.bonsSortie} ;
 *       l'annuler : TOUT (annulation d'une pièce validée) ;</li>
 *   <li>clôturer un inventaire : VALIDATION sur {@code stock.inventaires} ; l'annuler : TOUT ;</li>
 *   <li>supprimer un article ou une catégorie : TOUT sur {@code stock.catalogue} ;</li>
 *   <li>agir sur le document d'un autre auteur (modifier, soumettre, reprendre, abandonner) :
 *       VALIDATION sur {@code stock.workflowValidation} (l'ancien contrôleur de stock et la
 *       Direction), sinon l'auteur seul.</li>
 * </ul>
 * Refus : {@link StockAccesRefuseException} (403).
 */
@Service
@RequiredArgsConstructor
public class HabilitationStock {

    public static final String WORKFLOW = "stock.workflowValidation";

    private final Droits droits;
    private final CurrentUserProvider currentUser;

    /** Exige le niveau sur la sous-rubrique. */
    public void exiger(String cle, NiveauDroit niveau, String action) {
        if (!droits.peut(cle, niveau)) {
            throw new StockAccesRefuseException(action + " : niveau " + niveau + " requis sur " + cle);
        }
    }

    /** Peut agir sur les documents de tous les auteurs. */
    public boolean agitPourTousLesAuteurs() {
        return droits.peut(WORKFLOW, NiveauDroit.VALIDATION);
    }

    /**
     * Actions réservées à l'auteur d'un document (modifier, soumettre, reprendre, abandonner), les
     * gestionnaires du workflow gardant la main sur tous les documents.
     *
     * <p>⚠ Repli transitoire : sur les documents créés <b>avant</b> l'ajout de {@code creeParEmail},
     * le champ est nul et la propriété est considérée comme acquise.
     */
    public void exigerCreateurOuGestionnaire(String creeParEmail, String action) {
        if (agitPourTousLesAuteurs()) {
            return;
        }
        if (creeParEmail == null || creeParEmail.isBlank()) {
            return;
        }
        String courant = currentUser.currentEmail();
        if (courant == null || !creeParEmail.trim().equalsIgnoreCase(courant.trim())) {
            throw new StockAccesRefuseException(action
                    + " réservé à l'auteur du document et aux gestionnaires du workflow de validation");
        }
    }
}
