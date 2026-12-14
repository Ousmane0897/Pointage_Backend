package com.example.Pointage_Cleanic.controllers.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.ArticleReferenceDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielArticleLecture;
import com.example.Pointage_Cleanic.util.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Référentiel article en lecture (lot 1 / 1e, D8) : sélecteurs du Stock, de la Chimie (matières
 * premières, emballages) et du Terrain (produits phyto, matériel). Lecture seule.
 */
@RestController
@RequestMapping("/api/referentiels/articles")
@RequiredArgsConstructor
@Tag(name = "referentiels")
@PreAuthorize(DroitsExpr.REFERENTIEL_ARTICLES)
public class ReferentielArticlesController {

    private final ReferentielArticleLecture lecture;

    @GetMapping
    @Operation(operationId = "rechercherArticlesReferentiel")
    public PageResponse<ArticleReferenceDto> rechercher(@RequestParam(required = false) String q,
                                                        @RequestParam(required = false) List<String> famille,
                                                        @RequestParam(defaultValue = "true") Boolean actif,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "50") int size) {
        return lecture.rechercher(q, famille, actif, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireArticleReferentiel")
    public ArticleReferenceDto parId(@PathVariable String id) {
        return lecture.parId(id);
    }
}
