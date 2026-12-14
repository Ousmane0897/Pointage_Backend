package com.example.Pointage_Cleanic.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Règle du référentiel article (lot 1 / 1e), avec son code d'erreur et son statut :
 * <ul>
 *   <li>{@code ARTICLE_UTILISE} (409) : désactivation d'un article encore en stock ou lié à une
 *       matière première, un produit phyto ou une unité de matériel actifs ;</li>
 *   <li>{@code ARTICLE_REQUIS} (422) : modification de la fiche d'une unité de matériel encore sans
 *       article (écart 1 de 1e, corrigé le 14/12).</li>
 * </ul>
 */
@Getter
public class ReferentielArticleException extends RuntimeException {

    private final String code;
    private final HttpStatus statut;

    private ReferentielArticleException(String code, HttpStatus statut, String message) {
        super(message);
        this.code = code;
        this.statut = statut;
    }

    public static ReferentielArticleException articleUtilise(String message) {
        return new ReferentielArticleException("ARTICLE_UTILISE", HttpStatus.CONFLICT, message);
    }

    public static ReferentielArticleException articleRequis(String message) {
        return new ReferentielArticleException("ARTICLE_REQUIS", HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
