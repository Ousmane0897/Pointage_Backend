package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.rh.TypeAbsence;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.RhAbsence;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Masquage des champs {@code @Sensible} (lot 1 / 1g, D9, décisions C2 et C7, CDC §14) :
 * {@code MasquageSerialisationTest}, {@code MasquageEcritureIT}, {@code ExportMasqueIT} et
 * {@code DonneesSanteIT} du plan, réunis.
 */
class MasquageSensibleIT extends SecuriteITBase {

    private JsonNode lire(String route, String jeton) throws Exception {
        MockHttpServletResponse r = mockMvc.perform(avec(get(route), jeton)).andReturn().getResponse();
        String corps = r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(r.getStatus()).as(route + " " + corps).isEqualTo(200);
        return objectMapper.readTree(corps);
    }

    private String grille(String code, long salaire) {
        mongoTemplate.remove(new Query(Criteria.where("code").is(code)), CategorieProfessionnelle.class);
        return mongoTemplate.save(CategorieProfessionnelle.builder().code(code).libelle("Catégorie " + code)
                .versions(new java.util.ArrayList<>(java.util.List.of(com.example.Pointage_Cleanic.entities.rh.VersionGrille.builder()
                        .numero(1).dateEffet(java.time.LocalDate.of(2000, 1, 1)).salaireBase(salaire)
                        .primes(java.util.List.of(com.example.Pointage_Cleanic.entities.rh.PrimeCategorie.builder()
                                .libelle("Transport").montant(20_000L).build())).build())))
                .actif(true).build()).getId();
    }

    // ─── Lecture (MasquageSerialisation) ─────────────────────────────────────────────────────

    @Test
    void salaire_masque_sans_salaires_visible_avec() throws Exception {
        String id = grille("MASQ-1", 250_000);
        String sans = jetonCompte("grille.sans@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.SAISIE), Set.of());
        String avec = jetonCompte("grille.avec@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.SAISIE),
                EnumSet.of(DroitSensible.SALAIRES));

        JsonNode masque = lire("/api/paie/grille-salariale/" + id, sans);
        assertThat(masque.get("salaireBase").isNull()).isTrue();
        assertThat(masque.get("primes").isNull()).as("primes sous SALAIRES (1f)").isTrue();
        assertThat(masque.get("versions").get(0).get("salaireBase").isNull()).as("versions masquées").isTrue();
        assertThat(masque.get("libelle").asText()).isEqualTo("Catégorie MASQ-1");
        assertThat(masque.get("_masques").toString()).contains("salaireBase", "primes", "indemnites");
        assertThat(masque.toString()).doesNotContain("250000").doesNotContain("20000");

        JsonNode visible = lire("/api/paie/grille-salariale/" + id, avec);
        assertThat(visible.get("salaireBase").asLong()).isEqualTo(250_000);
        assertThat(visible.get("versions").get(0).get("salaireBase").asLong()).isEqualTo(250_000);
        assertThat(visible.has("_masques")).isFalse();
    }

    // ─── Écriture (C2) ───────────────────────────────────────────────────────────────────────

    @Test
    void saisie_sans_salaires_conserve_le_salaire_et_refuse_une_valeur() throws Exception {
        String id = grille("MASQ-2", 300_000);
        String sans = jetonCompte("grille.saisie@cleanic.sn", Map.of("rh.grilleSalariale", NiveauDroit.SAISIE), Set.of());

        MockHttpServletResponse ok = mockMvc.perform(avec(put("/api/paie/grille-salariale/{id}", id), sans)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("code", "MASQ-2", "libelle", "Libellé modifié"))))
                .andReturn().getResponse();
        assertThat(ok.getStatus()).as(ok.getContentAsString()).isEqualTo(200);
        CategorieProfessionnelle enBase = mongoTemplate.findById(id, CategorieProfessionnelle.class);
        assertThat(enBase.getLibelle()).isEqualTo("Libellé modifié");
        assertThat(enBase.getVersions().get(0).getSalaireBase()).as("salaire inchangé en base").isEqualTo(300_000L);

        MockHttpServletResponse refuse = mockMvc.perform(avec(put("/api/paie/grille-salariale/{id}", id), sans)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("code", "MASQ-2", "libelle", "x", "salaireBase", 1))))
                .andReturn().getResponse();
        assertThat(refuse.getStatus()).isEqualTo(403);
        assertThat(refuse.getContentAsString()).contains("CHAMP_SENSIBLE").doesNotContain("300000");
        assertThat(mongoTemplate.findById(id, CategorieProfessionnelle.class).getVersions()).hasSize(1);
        assertThat(mongoTemplate.findById(id, CategorieProfessionnelle.class).getVersions().get(0).getSalaireBase())
                .isEqualTo(300_000L);
    }

    // ─── Exports (C7) ────────────────────────────────────────────────────────────────────────

    @Test
    void sans_prix_achat_la_colonne_d_export_est_vide() throws Exception {
        mongoTemplate.remove(new Query(Criteria.where("code").is("MASQ-ART")), ProduitStock.class);
        String produit = mongoTemplate.save(ProduitStock.builder().code("MASQ-ART").libelle("Article masqué")
                .prixUnitaire(1_250).actif(true).build()).getId();
        String sansPrix = jetonCompte("stock.sans.prix@cleanic.sn",
                Map.of("stock.catalogue", NiveauDroit.SAISIE, "stock.etatStock", NiveauDroit.LECTURE), Set.of());

        // Les exports du Stock sont faits par le front à partir de la réponse JSON : colonne vide.
        JsonNode p = lire("/api/stock/produits/" + produit, sansPrix);
        assertThat(p.get("prixUnitaire").isNull()).isTrue();
        assertThat(p.get("_masques").toString()).contains("prixUnitaire");
    }

    @Test
    void export_serveur_refuse_sans_exporter_et_colonnes_de_salaire_vides_sans_salaires() throws Exception {
        String id = "decl-masq-1g";
        mongoTemplate.getCollection("declarations_sociales").deleteMany(new Document("_id", id));
        mongoTemplate.getCollection("declarations_sociales").insertOne(new Document("_id", id)
                .append("type", "IPRES_MENSUELLE").append("statut", "BROUILLON").append("effectif", 1)
                .append("lignes", java.util.List.of(new Document("matricule", "M1").append("nom", "Diop")
                        .append("prenom", "Awa").append("numeroIpres", "IPRES-777").append("brutImposable", 987_654L))));
        String sansExport = jetonCompte("decl.sans.export@cleanic.sn", Map.of("rh.declarations", NiveauDroit.SAISIE), Set.of());
        assertThat(mockMvc.perform(avec(get("/api/paie/declarations-sociales/export/excel").param("id", id), sansExport))
                .andReturn().getResponse().getStatus()).isEqualTo(403);

        String sansSalaires = jetonCompte("decl.sans.salaires@cleanic.sn", Map.of("rh.declarations", NiveauDroit.SAISIE),
                EnumSet.of(DroitSensible.EXPORTER));
        MockHttpServletResponse r = mockMvc.perform(avec(get("/api/paie/declarations-sociales/export/excel").param("id", id),
                sansSalaires)).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        String contenu = texteExcel(r.getContentAsByteArray());
        assertThat(contenu).contains("Diop").doesNotContain("IPRES-777").doesNotContain("987654");

        String avecSalaires = jetonCompte("decl.avec.salaires@cleanic.sn", Map.of("rh.declarations", NiveauDroit.SAISIE),
                EnumSet.of(DroitSensible.EXPORTER, DroitSensible.SALAIRES));
        String complet = texteExcel(mockMvc.perform(avec(get("/api/paie/declarations-sociales/export/excel").param("id", id),
                avecSalaires)).andReturn().getResponse().getContentAsByteArray());
        assertThat(complet).contains("IPRES-777").contains("987654");
    }

    private static String texteExcel(byte[] octets) throws Exception {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(octets))) {
            StringBuilder sb = new StringBuilder();
            org.apache.poi.ss.usermodel.DataFormatter f = new org.apache.poi.ss.usermodel.DataFormatter();
            for (org.apache.poi.ss.usermodel.Row row : wb.getSheetAt(0)) {
                for (org.apache.poi.ss.usermodel.Cell c : row) {
                    sb.append(f.formatCellValue(c).replace(" ", "").replace(" ", "").replace(",", "")).append('|');
                }
            }
            return sb.toString();
        }
    }

    // ─── Données de santé (CDC §14) ──────────────────────────────────────────────────────────

    @Test
    void motif_medical_visible_par_la_rh_et_l_interesse_absent_pour_les_autres() throws Exception {
        // L'absence d'un agent, lue par son supérieur (qui voit ses subordonnés), par la RH et par lui-même.
        String agent = "emp-sante-1g";
        String chef = "emp-chef-sante-1g";
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", new Document("$in", List.of(agent, chef))));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", chef).append("matricule", "SANTE-C")
                .append("nom", "Chef").append("prenom", "Equipe").append("email", "chef.sante@cleanic.sn").append("statut", "ACTIF"));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", agent).append("matricule", "SANTE-A")
                .append("nom", "Diop").append("prenom", "Awa").append("email", "agent.sante@cleanic.sn")
                .append("superieurHierarchiqueId", chef).append("statut", "ACTIF"));
        mongoTemplate.remove(new Query(Criteria.where("employeId").is(agent)), RhAbsence.class);
        String id = mongoTemplate.save(RhAbsence.builder().employeId(agent).nom("Diop").prenom("Awa")
                .type(TypeAbsence.MALADIE).motif("Hospitalisation").dateDebut(LocalDate.now()).dateFin(LocalDate.now())
                .nombreJours(1).build()).getId();

        String superieur = jetonCompte("chef.sante@cleanic.sn", Map.of("rh.conges", NiveauDroit.SAISIE), Set.of());
        JsonNode autre = lire("/api/temps-presences/absences/" + id, superieur);
        assertThat(autre.get("type").isNull()).isTrue();
        assertThat(autre.get("motif").isNull()).isTrue();
        assertThat(autre.get("_masques").toString()).contains("type", "motif");
        assertThat(autre.get("dateDebut").isNull()).as("l'absence reste visible : « absent »").isFalse();

        String rh = jetonCompte("rh.absences@cleanic.sn",
                Map.of("rh.absences", NiveauDroit.LECTURE, "rh.conges", NiveauDroit.VALIDATION), Set.of());
        assertThat(lire("/api/temps-presences/absences/" + id, rh).get("type").asText()).isEqualTo("MALADIE");

        Compte interesse = compte("agent.sante@cleanic.sn", profilDeTest(Map.of("rh.conges", NiveauDroit.SAISIE), Set.of()));
        interesse.setEmployeId(agent);
        mongoTemplate.save(interesse);
        serviceDroits.invaliderTout();
        assertThat(lire("/api/temps-presences/absences/" + id, jeton(interesse)).get("motif").asText())
                .isEqualTo("Hospitalisation");
    }

    @Test
    void qui_ecrit_une_absence_voit_ses_donnees_de_sante() throws Exception {
        // Écart 5 accepté sous condition (02/12) : la santé n'est pas protégée en écriture, donc
        // l'écriture est réservée à qui la voit (SAISIE sur rh.absences), jamais à l'aveugle.
        String agent = "emp-sante-ecriture-1g";
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", agent));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", agent).append("matricule", "SANTE-E")
                .append("nom", "Ndiaye").append("prenom", "Fatou").append("email", "agent.ecriture@cleanic.sn")
                .append("statut", "ACTIF"));
        mongoTemplate.remove(new Query(Criteria.where("employeId").is(agent)), RhAbsence.class);
        String id = mongoTemplate.save(RhAbsence.builder().employeId(agent).nom("Ndiaye").prenom("Fatou")
                .type(TypeAbsence.MALADIE).motif("Repos médical").dateDebut(LocalDate.now()).dateFin(LocalDate.now())
                .nombreJours(1).build()).getId();
        String corps = "{\"employeId\":\"" + agent + "\",\"type\":\"MALADIE\",\"motif\":\"Autre motif\","
                + "\"dateDebut\":\"" + LocalDate.now() + "\",\"dateFin\":\"" + LocalDate.now() + "\"}";
        java.util.function.Function<String, org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder> creer =
                jeton -> (org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder)
                        avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .multipart("/api/temps-presences/absences")
                                .file(new org.springframework.mock.web.MockMultipartFile("absence", "", "application/json",
                                        corps.getBytes(java.nio.charset.StandardCharsets.UTF_8))), jeton);
        java.util.function.Function<String, org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder> modifier =
                jeton -> {
                    var req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .multipart("/api/temps-presences/absences/" + id)
                            .file(new org.springframework.mock.web.MockMultipartFile("absence", "", "application/json",
                                    corps.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    req.with(r -> { r.setMethod("PUT"); return r; });
                    return (org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder) avec(req, jeton);
                };

        // Les autres sous-rubriques qui ouvrent la lecture des absences, sans rh.absences : santé masquée
        // (motif_medical_visible_par_la_rh…), donc aucune écriture, même au niveau TOUT.
        for (String cle : List.of("rh.conges", "rh.dossierEmploye")) {
            String jeton = jetonCompte("ecrivain." + cle + "@cleanic.sn", Map.of(cle, NiveauDroit.TOUT), Set.of());
            assertThat(mockMvc.perform(creer.apply(jeton)).andReturn().getResponse().getStatus()).as(cle + " : création").isEqualTo(403);
            assertThat(mockMvc.perform(modifier.apply(jeton)).andReturn().getResponse().getStatus()).as(cle + " : modification").isEqualTo(403);
            assertThat(mockMvc.perform(avec(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .delete("/api/temps-presences/absences/" + id), jeton)).andReturn().getResponse().getStatus())
                    .as(cle + " : suppression").isEqualTo(403);
        }

        // rh.absences en SAISIE : écrit, et voit ce qu'il écrit. Le périmètre de lecture des absences suit
        // le circuit des congés (RH = VALIDATION sur rh.conges), comme pour un compte RH réel.
        String rh = jetonCompte("ecrivain.rh.absences@cleanic.sn",
                Map.of("rh.absences", NiveauDroit.SAISIE, "rh.conges", NiveauDroit.VALIDATION), Set.of());
        assertThat(lire("/api/temps-presences/absences/" + id, rh).get("motif").asText()).isEqualTo("Repos médical");
        MockHttpServletResponse modifie = mockMvc.perform(modifier.apply(rh)).andReturn().getResponse();
        assertThat(modifie.getStatus()).as(modifie.getContentAsString()).isEqualTo(200);
        assertThat(objectMapper.readTree(modifie.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .get("motif").asText()).isEqualTo("Autre motif");
        MockHttpServletResponse cree = mockMvc.perform(creer.apply(rh)).andReturn().getResponse();
        assertThat(cree.getStatus()).as(cree.getContentAsString()).isEqualTo(201);
        assertThat(objectMapper.readTree(cree.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .get("type").asText()).isEqualTo("MALADIE");
    }
}
