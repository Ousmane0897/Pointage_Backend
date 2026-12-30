package com.example.Pointage_Cleanic.Dto.comptes;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Étape du second facteur (lot 1 / 1k, D9) : réponse 202 de {@code POST /api/login} quand le compte
 * l'exige, et réponse 200 de {@code POST /api/login/deuxieme-facteur/renvoyer}. Jamais de jeton ni
 * de code.
 *
 * @param deuxiemeFacteurRequis toujours {@code true} : distingue l'étape d'une session ouverte
 * @param defi                  jeton d'étape opaque, à renvoyer avec le code (usage unique)
 * @param telephoneMasque       numéro qui reçoit le code, masqué ({@code +221 •• ••• •• 34})
 * @param expireDansSecondes    validité du code envoyé
 * @param delaiRenvoiSecondes   délai daté à respecter avant de demander un nouveau code ; le
 *                              serveur reste juge (429 {@code ENVOIS_LIMITES})
 */
@Schema(name = "EtapeDeuxiemeFacteurDto", requiredProperties = {"deuxiemeFacteurRequis", "defi", "telephoneMasque",
        "expireDansSecondes", "delaiRenvoiSecondes"})
public record EtapeDeuxiemeFacteurDto(boolean deuxiemeFacteurRequis, String defi, String telephoneMasque,
                                      long expireDansSecondes, long delaiRenvoiSecondes) {
}
