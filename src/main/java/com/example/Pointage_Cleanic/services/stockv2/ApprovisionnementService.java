package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.SuggestionApproDto;
import com.example.Pointage_Cleanic.entities.stockv2.MouvementStock;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.repositories.stockv2.MouvementStockRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.ProduitStockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ApprovisionnementService {

    private final ProduitStockRepository produitRepository;
    private final MouvementStockRepository mouvementRepository;
    private final StockBalanceService balanceService;
    private final MongoTemplate mongoTemplate;
    private final SeuilsStock seuils;

    /** {@code nMois} absent : paramètre {@code stock.appro.nbMoisConsommation} en vigueur aujourd'hui (1c). */
    public List<SuggestionApproDto> suggestions(Integer nMois, String siteId, String categorieId, String fournisseur) {
        return suggestions(nMois, siteId, categorieId, null, fournisseur);
    }

    /** {@code fournisseurId} (1f) : filtre par fiche fournisseur ; {@code fournisseur} : texte de l'instantané. */
    public List<SuggestionApproDto> suggestions(Integer nMois, String siteId, String categorieId,
                                                String fournisseurId, String fournisseur) {
        int horizon = (nMois == null || nMois < 1) ? seuils.nbMoisAppro(null) : nMois;
        String site = (siteId == null || siteId.isBlank()) ? null : siteId;
        LocalDate debut = LocalDate.now().minusMonths(horizon);

        List<ProduitStock> produits = produitRepository.findAll().stream()
                .filter(p -> categorieId == null || categorieId.isBlank() || categorieId.equals(p.getCategorieId()))
                .filter(p -> fournisseurId == null || fournisseurId.isBlank()
                        || fournisseurId.equals(p.getFournisseurPrincipalId()))
                .filter(p -> fournisseur == null || fournisseur.isBlank()
                        || (p.getFournisseurPrincipal() != null
                        && p.getFournisseurPrincipal().toLowerCase().contains(fournisseur.toLowerCase())))
                .toList();

        if (produits.isEmpty()) {
            return List.of();
        }

        // Sorties par produit sur la fenêtre [debut, aujourd'hui]
        Query query = new Query(Criteria.where("date").gte(debut)
                .and("produitId").in(produits.stream().map(ProduitStock::getId).toList()));
        MouvementsEffectifs.exclureAnnulations(query); // lot 1 / 1b : pièces annulées
        List<MouvementStock> mouvements = mongoTemplate.find(query, MouvementStock.class);
        Map<String, Double> sortiesParProduit = mouvements.stream()
                .collect(Collectors.groupingBy(MouvementStock::getProduitId,
                        Collectors.summingDouble(m -> StockImpactCalculator.sortie(m, site))));

        List<SuggestionApproDto> suggestions = new ArrayList<>();
        for (ProduitStock p : produits) {
            double stockActuel = site == null
                    ? balanceService.quantiteTotale(p.getId())
                    : balanceService.quantite(p.getId(), site);
            double consommationMoyenne = sortiesParProduit.getOrDefault(p.getId(), 0.0) / horizon;
            double consommationPrevisionnelle = consommationMoyenne; // projection sur 1 mois
            double besoin = p.getSeuilAlerte() + consommationPrevisionnelle - stockActuel;
            if (besoin <= 0) {
                continue;
            }
            double quantiteSuggeree = Math.ceil(besoin);
            long montantEstime = Math.round(quantiteSuggeree * p.getPrixUnitaire());
            suggestions.add(SuggestionApproDto.builder()
                    .produitId(p.getId())
                    .produitCode(p.getCode())
                    .produitLibelle(p.getLibelle())
                    .unite(p.getUnite())
                    .fournisseurPrincipalId(p.getFournisseurPrincipalId())
                    .fournisseurPrincipal(p.getFournisseurPrincipal())
                    .stockActuel(stockActuel)
                    .seuilAlerte(p.getSeuilAlerte())
                    .consommationMoyenne(consommationMoyenne)
                    .consommationPrevisionnelle(consommationPrevisionnelle)
                    .besoin(besoin)
                    .quantiteSuggeree(quantiteSuggeree)
                    .prixUnitaire(p.getPrixUnitaire())
                    .montantEstime(montantEstime)
                    .build());
        }
        return suggestions;
    }
}
