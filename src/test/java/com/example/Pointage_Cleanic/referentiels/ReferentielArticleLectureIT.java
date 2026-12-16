package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.example.Pointage_Cleanic.migrations.ProfilsReferentielArticlesMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielArticleLecture;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Référentiel article en lecture (lot 1 / 1e, D8), sécurité active : un article créé au Stock est
 * lisible par la Chimie et le Terrain sur {@code /api/referentiels/articles} ; recherche côté
 * serveur (page ≤ 200) ; coût masqué sans {@code PRIX_ACHAT} ; lecture en lot ; ChangeUnit 0047.
 */
class ReferentielArticleLectureIT extends SecuriteITBase {

    private static final String PREFIXE = "REFART-";

    @Autowired private ReferentielArticleLecture lecture;
    @Autowired private ProfilsReferentielArticlesMigration migration0047;

    private String stock;

    @BeforeEach
    void preparer() {
        nettoyer();
        stock = jetonCompte("stock.refart@cleanic.sn", Map.of("stock.catalogue", NiveauDroit.LECTURE), Set.of());
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("code").regex("^" + PREFIXE)), ProduitStock.class);
    }

    private ProduitStock article(String suffixe, String libelle, String famille, boolean actif) {
        return mongoTemplate.insert(ProduitStock.builder().code(PREFIXE + suffixe).libelle(libelle).famille(famille)
                .nature("MATERIEL".equals(famille) ? NatureArticle.DURABLE : NatureArticle.CONSOMMABLE)
                .unite(UniteStock.PIECE).prixUnitaire(1500).actif(actif).build());
    }

    private JsonNode lire(String jeton, String... params) throws Exception {
        var req = get("/api/referentiels/articles");
        for (int i = 0; i < params.length; i += 2) {
            req = req.param(params[i], params[i + 1]);
        }
        MvcResult r = mockMvc.perform(avec(req, jeton)).andReturn();
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);
        return objectMapper.readTree(r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void un_article_du_stock_est_lisible_par_la_chimie_et_le_terrain() throws Exception {
        String id = article("A", "Soude caustique", "MATIERES_PREMIERES", true).getId();

        Map<String, String> lecteurs = Map.of(
                "Stock", stock,
                "Chimie", jetonCompte("chimie.refart@cleanic.sn", Map.of("productionChimie.matieresPremieres", NiveauDroit.LECTURE), Set.of()),
                "Terrain", jetonCompte("terrain.refart@cleanic.sn", Map.of("terrain.materiel", NiveauDroit.LECTURE), Set.of()),
                "Référentiel seul", jetonCompte("ref.refart@cleanic.sn", Map.of("referentiels.articles", NiveauDroit.LECTURE), Set.of()));
        for (Map.Entry<String, String> l : lecteurs.entrySet()) {
            JsonNode contenu = lire(l.getValue(), "q", PREFIXE + "A").get("content");
            assertThat(contenu).as(l.getKey()).hasSize(1);
            assertThat(contenu.get(0).get("id").asText()).isEqualTo(id);
            assertThat(contenu.get(0).get("familleLibelle").asText()).isEqualTo("Matières premières");
            assertThat(mockMvc.perform(avec(get("/api/referentiels/articles/{id}", id), l.getValue()))
                    .andReturn().getResponse().getStatus()).as(l.getKey() + " par id").isEqualTo(200);
        }

        assertThat(mockMvc.perform(get("/api/referentiels/articles")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(avec(get("/api/referentiels/articles"), jetonAdmin())).andReturn().getResponse().getStatus())
                .as("ADMIN seul : aucun module consommateur").isEqualTo(403);
        String rh = jetonCompte("rh.refart@cleanic.sn", Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of());
        assertThat(mockMvc.perform(avec(get("/api/referentiels/articles"), rh)).andReturn().getResponse().getStatus())
                .as("la RH ne choisit pas d'articles").isEqualTo(403);
        assertThat(mockMvc.perform(avec(get("/api/referentiels/articles/{id}", "inconnu"), stock))
                .andReturn().getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void recherche_par_texte_et_familles_articles_actifs_par_defaut() throws Exception {
        article("B1", "Bidon 5 L", "EMBALLAGES", true);
        article("B2", "Monobrosse", "MATERIEL", true);
        article("B3", "Soude", "MATIERES_PREMIERES", true);
        article("B4", "Bidon ancien", "EMBALLAGES", false);

        JsonNode parFamilles = lire(stock, "q", PREFIXE + "B", "famille", "EMBALLAGES", "famille", "MATIERES_PREMIERES");
        assertThat(parFamilles.get("totalElements").asLong()).isEqualTo(2);
        assertThat(parFamilles.get("content").findValuesAsText("code"))
                .containsExactly(PREFIXE + "B1", PREFIXE + "B3"); // tri par libellé

        assertThat(lire(stock, "q", "bidon").get("content").findValuesAsText("code"))
                .as("insensible à la casse, inactifs exclus").containsExactly(PREFIXE + "B1");
        assertThat(lire(stock, "q", PREFIXE + "B", "actif", "false").get("content").findValuesAsText("code"))
                .containsExactly(PREFIXE + "B4");
    }

    @Test
    void page_bornee_a_200() throws Exception {
        List<ProduitStock> lot = new ArrayList<>();
        for (int i = 0; i < 205; i++) {
            lot.add(ProduitStock.builder().code(PREFIXE + "P" + i).libelle("Article " + i).famille("CONSOMMABLES")
                    .nature(NatureArticle.CONSOMMABLE).unite(UniteStock.PIECE).actif(true).build());
        }
        mongoTemplate.insertAll(lot);

        JsonNode page = lire(stock, "q", PREFIXE + "P", "size", "500");
        assertThat(page.get("content")).hasSize(200);
        assertThat(page.get("totalElements").asLong()).isEqualTo(205);
    }

    @Test
    void cout_masque_sans_prix_achat() throws Exception {
        article("C", "Gants nitrile", "EPI_TENUES", true);

        JsonNode masque = lire(stock, "q", PREFIXE + "C").get("content").get(0);
        assertThat(masque.get("coutUnitaire").isNull()).isTrue();
        assertThat(masque.get("_masques").toString()).contains("coutUnitaire");

        String achats = jetonCompte("achats.refart@cleanic.sn", Map.of("stock.catalogue", NiveauDroit.LECTURE),
                Set.of(DroitSensible.PRIX_ACHAT));
        JsonNode visible = lire(achats, "q", PREFIXE + "C").get("content").get(0);
        assertThat(visible.get("coutUnitaire").asLong()).isEqualTo(1500);
        assertThat(visible.has("_masques")).isFalse();
    }

    @Test
    void lecture_en_lot_et_chargement_d_un_id_recu() {
        ProduitStock a = article("D1", "A", "CONSOMMABLES", true);
        ProduitStock b = article("D2", "B", "CONSOMMABLES", false);

        assertThat(lecture.articles(List.of(a.getId(), b.getId(), a.getId(), "absent"))).containsOnlyKeys(a.getId(), b.getId());
        assertThat(lecture.articles(List.of())).isEmpty();
        assertThat(lecture.charger(a.getId()).getCode()).isEqualTo(PREFIXE + "D1");
        assertThatThrownBy(() -> lecture.charger("absent")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> lecture.charger(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void migration_0047_porte_le_droit_sur_les_profils_de_depart_sans_baisser() {
        Profil origine = profil("RESPONSABLE_STOCK");
        var droitsOrigine = origine.getDroits();
        Query rapports = new Query(Criteria.where("migrationId").is(ProfilsReferentielArticlesMigration.ID));
        try {
            Map<String, NiveauDroit> sans = origine.droitsParCle();
            sans.remove("referentiels.articles");
            enregistrer("RESPONSABLE_STOCK", sans);
            mongoTemplate.remove(rapports, RapportMigration.COLLECTION);

            migration0047.executer();

            assertThat(profil("RESPONSABLE_STOCK").droitsParCle()).containsEntry("referentiels.articles", NiveauDroit.LECTURE);
            assertThat(profil(Profil.ADMIN).droitsParCle().getOrDefault("referentiels.articles", NiveauDroit.AUCUN))
                    .as("ADMIN ne lit pas les référentiels").isEqualTo(NiveauDroit.AUCUN);
            assertThat(mongoTemplate.count(rapports, RapportMigration.COLLECTION)).isEqualTo(1);
            assertThat(mongoTemplate.findOne(rapports, org.bson.Document.class, RapportMigration.COLLECTION).toJson())
                    .contains("RESPONSABLE_STOCK");

            migration0047.executer();
            assertThat(mongoTemplate.count(rapports, RapportMigration.COLLECTION)).as("rejeu sans effet").isEqualTo(1);

            Map<String, NiveauDroit> releve = profil("RESPONSABLE_STOCK").droitsParCle();
            releve.put("referentiels.articles", NiveauDroit.TOUT);
            enregistrer("RESPONSABLE_STOCK", releve);
            migration0047.executer();
            assertThat(profil("RESPONSABLE_STOCK").droitsParCle()).as("jamais baissé")
                    .containsEntry("referentiels.articles", NiveauDroit.TOUT);
        } finally {
            Profil p = profil("RESPONSABLE_STOCK");
            p.setDroits(droitsOrigine);
            mongoTemplate.save(p);
            mongoTemplate.remove(rapports, RapportMigration.COLLECTION);
        }
    }

    private void enregistrer(String code, Map<String, NiveauDroit> droits) {
        Profil p = profil(code);
        p.setDroits(Profil.versListe(droits));
        mongoTemplate.save(p);
    }
}
