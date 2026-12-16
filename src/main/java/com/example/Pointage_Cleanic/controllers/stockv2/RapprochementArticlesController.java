package com.example.Pointage_Cleanic.controllers.stockv2;

import com.example.Pointage_Cleanic.Dto.rapprochements.DecisionRapprochementArticleRequest;
import com.example.Pointage_Cleanic.Dto.rapprochements.RapprochementArticleDto;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.services.stockv2.RapprochementArticlesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Catalogue › Cas à trancher (lot 1 / 1e) : cas laissés par les migrations 0040, 0041, 0043, 0044
 * et 0045. Lecture : {@code stock.catalogue} en LECTURE ; décision : VALIDATION (écart E4 ;
 * {@code NiveauxExplicitesArchTest}).
 */
@Tag(name = "rapprochements")
@RestController
@RequestMapping("/api/stock/catalogue/rapprochements")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('stock.catalogue', 'LECTURE')")
public class RapprochementArticlesController {

    private final RapprochementArticlesService service;

    @GetMapping
    @Operation(operationId = "listerRapprochementsArticles")
    public List<RapprochementArticleDto> lister(@RequestParam(required = false) StatutRapprochement statut,
                                                @RequestParam(required = false) NatureRapprochement nature) {
        return service.lister(statut, nature);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "lireRapprochementArticle")
    public RapprochementArticleDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @PostMapping("/{id}/decider")
    @PreAuthorize("@droits.peut('stock.catalogue', 'VALIDATION')")
    @Operation(operationId = "deciderRapprochementArticle")
    public RapprochementArticleDto decider(@PathVariable String id,
                                           @Valid @RequestBody DecisionRapprochementArticleRequest requete) {
        return service.decider(id, requete);
    }
}
