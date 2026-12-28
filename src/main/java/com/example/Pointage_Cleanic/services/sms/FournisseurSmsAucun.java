package com.example.Pointage_Cleanic.services.sms;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Aucun fournisseur SMS configuré (lot 1 / 1k ; défaut en prod tant que la Direction n'a pas choisi,
 * Q3). L'application démarre ; la double authentification et tout ce qui exige un SMS restent
 * désactivés, ce que disent le journal au démarrage ({@link EtatSms}) et l'écran d'administration.
 */
@Component
@ConditionalOnProperty(name = "sms.fournisseur", havingValue = FournisseurSmsAucun.NOM)
public class FournisseurSmsAucun implements FournisseurSms {

    public static final String NOM = "aucun";

    @Override
    public String nom() {
        return NOM;
    }

    @Override
    public boolean disponible() {
        return false;
    }

    @Override
    public ResultatEnvoi envoyer(String numeroE164, String message, String reference) {
        return ResultatEnvoi.echec("Aucun fournisseur SMS configuré");
    }
}
