package com.example.Pointage_Cleanic.Dto.rapprochements;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;

import java.time.Instant;
import java.util.List;

/**
 * Cas à trancher du catalogue (lot 1 / 1e) : famille d'un article (0040), produit de l'ancien
 * catalogue (0041), matière première (0043), produit phyto (0044), groupe du parc matériel (0045).
 *
 * @param objet      ce qui est à rattacher, décrit par ses anciennes valeurs (code, libellé, unité)
 * @param articles   articles candidats (code, libellé, famille, unité)
 * @param familles   familles proposées (reclassement) ; vide sinon
 * @param unites     unités du groupe (parc matériel) ; vide sinon
 */
public record RapprochementArticleDto(
        String id,
        NatureRapprochement nature,
        String collectionObjet,
        String objetId,
        String motif,
        ObjetArticle objet,
        List<ArticleCandidat> articles,
        List<String> familles,
        List<UniteMateriel> unites,
        StatutRapprochement statut,
        Decision decision,
        Instant creeLe,
        Long version) {

    public record ObjetArticle(String code, String libelle, String unite, String detail) {
    }

    public record ArticleCandidat(String id, String code, String libelle, String famille, String unite, boolean actif) {
    }

    public record UniteMateriel(String id, String code, String nom, String numeroSerie) {
    }

    public record Decision(String action, String cibleId, String motif, String auteurNom, Instant le) {
    }
}
