package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.terrain.CategoriePhyto;
import com.example.Pointage_Cleanic.Enum.terrain.FrequencePassage;
import com.example.Pointage_Cleanic.entities.terrain.ContactClient;
import com.example.Pointage_Cleanic.entities.terrain.CoordonneesGps;
import com.example.Pointage_Cleanic.entities.terrain.CritereEvaluationTerrain;
import com.example.Pointage_Cleanic.entities.terrain.GrilleEvaluationTerrain;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.entities.terrain.ProduitPhytosanitaire;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.repositories.terrain.GrilleEvaluationTerrainRepository;
import com.example.Pointage_Cleanic.repositories.terrain.ProduitPhytoRepository;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Seed minimal du module Exploitation Terrain : 2 sites, 1 grille générique,
 * 1 produit phytosanitaire homologué.
 * Idempotent ({@code count() > 0} → on n'écrase rien).
 *
 * <p>Données de DÉMONSTRATION (sites fictifs) : profil {@code demo} seulement depuis le lot 1 / 1a
 * (décision D2 ; audit §4.3 « Seed de sites fictifs actif en production »). Les paramètres
 * d'escalade sont des paramètres datés depuis le lot 1 / 1c (défauts du catalogue, ChangeUnit 0016).
 */
@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
public class TerrainDemoSeed {

    private final SiteClientRepository siteRepository;
    private final GrilleEvaluationTerrainRepository grilleRepository;
    private final ProduitPhytoRepository produitPhytoRepository;
    private final MongoTemplate mongoTemplate;

    public void executer() {
        seedSites();
        seedGrilleGenerique();
        seedProduitPhyto();
    }

    private void seedSites() {
        if (siteRepository.count() > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<SiteClient> sites = List.of(
                SiteClient.builder()
                        .code("SITE-DKR-001")
                        .nom("Banque Atlantique — Siège Dakar")
                        .raisonSociale("Banque Atlantique Sénégal")
                        .adresse("Avenue Léopold Sédar Senghor")
                        .ville("Dakar")
                        .pays("Sénégal")
                        .coordonnees(CoordonneesGps.builder().latitude(14.6928).longitude(-17.4467).build())
                        .rayonToleranceM(100)
                        .contactPrincipal(ContactClient.builder()
                                .nom("Awa Ndiaye").fonction("Responsable des services généraux")
                                .telephone("+221770000001").email("awa.ndiaye@example.sn").build())
                        .frequencePassage(FrequencePassage.QUOTIDIEN)
                        .surfaceM2(1200d)
                        .actif(true)
                        .createdAt(now).updatedAt(now)
                        .build(),
                SiteClient.builder()
                        .code("SITE-THS-002")
                        .nom("Centre Commercial — Thiès")
                        .raisonSociale("SCI Les Manguiers")
                        .adresse("Rue du Commerce")
                        .ville("Thiès")
                        .pays("Sénégal")
                        .coordonnees(CoordonneesGps.builder().latitude(14.7910).longitude(-16.9256).build())
                        .rayonToleranceM(150)
                        .contactPrincipal(ContactClient.builder()
                                .nom("Modou Fall").fonction("Gérant")
                                .telephone("+221770000002").build())
                        .frequencePassage(FrequencePassage.HEBDOMADAIRE)
                        .surfaceM2(800d)
                        .actif(true)
                        .createdAt(now).updatedAt(now)
                        .build()
        );
        siteRepository.saveAll(sites);
        log.info("Terrain : 2 sites clients créés");
    }

    private void seedGrilleGenerique() {
        if (grilleRepository.count() > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        GrilleEvaluationTerrain grille = GrilleEvaluationTerrain.builder()
                .nom("Grille générique — Propreté")
                .siteId(null) // grille générique
                .criteres(List.of(
                        critere("Propreté des sols", "proprete_sols", 3d),
                        critere("Sanitaires", "sanitaires", 2d),
                        critere("Vitres et surfaces", "vitres", 1d),
                        critere("Gestion des déchets", "dechets", 2d)
                ))
                .noteSeuilConformite(3.5d)
                .actif(true)
                .createdAt(now).updatedAt(now)
                .build();
        grilleRepository.save(grille);
        log.info("Terrain : grille d'évaluation générique créée");
    }

    private CritereEvaluationTerrain critere(String libelle, String parametre, double poids) {
        return CritereEvaluationTerrain.builder()
                .libelle(libelle).parametre(parametre).poids(poids)
                .noteMin(0d).noteMax(5d).obligatoire(true)
                .build();
    }

    private void seedProduitPhyto() {
        if (produitPhytoRepository.count() > 0) {
            return;
        }
        // Le nom commercial est le libellé d'un article du catalogue (lot 1 / 1e).
        ObjectId articleId = new ObjectId();
        mongoTemplate.getCollection(ProduitStock.COLLECTION).insertOne(new Document("_id", articleId)
                .append("code", "PHY-DEMO-ROUNDUP").append("libelle", "Roundup Pro").append("famille", "CONSOMMABLES")
                .append("nature", "CONSOMMABLE").append("unite", "L").append("seuilAlerte", 0.0)
                .append("prixUnitaire", 0L).append("suiviParLot", false).append("actif", true).append("version", 0L));
        produitPhytoRepository.save(ProduitPhytosanitaire.builder()
                .articleId(articleId.toHexString())
                .matiereActive("Glyphosate 360 g/L")
                .categorie(CategoriePhyto.HERBICIDE)
                .numeroHomologation("MIRAH-2021-0457")
                .doseRecommandee("3 L/ha")
                .delaiReentreeHeures(6)
                .delaiAvantNouvelleApplicationJours(30)
                .fournisseurOrigine("Senchim")
                .actif(true)
                .createdAt(LocalDateTime.now())
                .build());
        log.info("Terrain : 1 produit phytosanitaire homologué créé");
    }
}