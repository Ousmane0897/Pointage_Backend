package com.example.Pointage_Cleanic.controllers.fichiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiers;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Routes {@code /api/fichiers} (lot 1 / 1i, D12) avec la chaîne de sécurité réelle : le droit se déduit
 * du propriétaire (403 sans lui), le périmètre cache un propriétaire hors de ses sites (404), le
 * justificatif d'absence suit la règle de santé et sa lecture va au journal des accès, le type vient
 * de la signature, une pièce se remplace ou se retire avec un motif, jamais supprimée.
 */
class FichiersSecuriteIT extends SecuriteITBase {

    private static final byte[] PDF = pdf();
    private static final String SITE_1 = "site-fichiers-1";

    @Autowired private StockageFichiers stockage;

    private final String article = new ObjectId().toHexString();
    private final String dossier = new ObjectId().toHexString();
    private final String absence = new ObjectId().toHexString();
    private final String sanction = new ObjectId().toHexString();

    @BeforeEach
    void jeu() {
        mongoTemplate.getCollection("articles").insertOne(new Document("_id", new ObjectId(article)).append("code", "FICH-ART"));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", new ObjectId(dossier))
                .append("matricule", "FICH-01").append("affectations", List.of(new Document("siteId", SITE_1))));
        mongoTemplate.getCollection("rh_absences").insertOne(new Document("_id", new ObjectId(absence)).append("employeId", dossier));
        mongoTemplate.getCollection("sanctions").insertOne(new Document("_id", new ObjectId(sanction)).append("employeId", dossier));
    }

    @AfterEach
    void menage() {
        for (String[] c : new String[][]{{"articles", article}, {"dossiers_employes", dossier}, {"rh_absences", absence},
                {"sanctions", sanction}}) {
            mongoTemplate.getCollection(c[0]).deleteOne(new Document("_id", new ObjectId(c[1])));
        }
        mongoTemplate.remove(new Query(Criteria.where("proprietaire.id").in(article, dossier, absence, sanction)), Fichier.class);
    }

    private String jetonDe(String email, Map<String, NiveauDroit> droits) {
        return jetonCompte(email, droits, Set.of());
    }

    private String stock() {
        return jetonDe("fichiers.stock@test.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE));
    }

    private MvcResult deposer(String jeton, TypeProprietaireFichier type, String id, CategorieFichier categorie, byte[] contenu,
                              int attendu) throws Exception {
        return mockMvc.perform(avec(multipart("/api/fichiers")
                        .file(new MockMultipartFile("fichier", "pièce d'essai.pdf", "application/pdf", contenu))
                        .param("proprietaireType", type.name()).param("proprietaireId", id)
                        .param("categorie", categorie.name()), jeton))
                .andExpect(status().is(attendu)).andReturn();
    }

    private String id(MvcResult r) throws Exception {
        return objectMapper.readTree(r.getResponse().getContentAsString()).get("id").asText();
    }

    @Test
    void sans_jeton_401_sans_droit_sur_le_proprietaire_403() throws Exception {
        mockMvc.perform(get("/api/fichiers").param("proprietaireType", "ARTICLE").param("proprietaireId", article))
                .andExpect(status().isUnauthorized());
        String rh = jetonDe("fichiers.rh@test.sn", Map.of("rh.dossierEmploye", NiveauDroit.TOUT));
        mockMvc.perform(avec(get("/api/fichiers").param("proprietaireType", "ARTICLE").param("proprietaireId", article), rh))
                .andExpect(status().isForbidden());
        deposer(rh, TypeProprietaireFichier.ARTICLE, article, CategorieFichier.AUTRE, PDF, 403);
        String lecture = jetonDe("fichiers.lecture@test.sn", Map.of("stock.catalogue", NiveauDroit.LECTURE));
        deposer(lecture, TypeProprietaireFichier.ARTICLE, article, CategorieFichier.AUTRE, PDF, 403);
    }

    @Test
    void une_piece_libre_se_depose_se_lit_a_l_identique_se_remplace_et_se_retire() throws Exception {
        String jeton = stock();
        String premier = id(deposer(jeton, TypeProprietaireFichier.ARTICLE, article, CategorieFichier.AUTRE, PDF, 201));

        MvcResult lu = mockMvc.perform(avec(get("/api/fichiers/" + premier), jeton)).andExpect(status().isOk()).andReturn();
        assertThat(lu.getResponse().getContentAsByteArray()).isEqualTo(PDF);
        assertThat(lu.getResponse().getContentType()).isEqualTo("application/pdf");
        assertThat(lu.getResponse().getHeader("Content-Disposition")).startsWith("inline;").contains("filename");

        byte[] v2 = pdf();
        v2[20] = 'Z';
        String second = id(mockMvc.perform(avec(multipart("/api/fichiers/" + premier + "/remplacer")
                .file(new MockMultipartFile("fichier", "v2.pdf", "application/pdf", v2)), jeton))
                .andExpect(status().isOk()).andExpect(jsonPath("$.remplace").value(premier)).andReturn());
        mockMvc.perform(avec(get("/api/fichiers").param("proprietaireType", "ARTICLE").param("proprietaireId", article), jeton))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(second));
        mockMvc.perform(avec(get("/api/fichiers").param("proprietaireType", "ARTICLE").param("proprietaireId", article)
                        .param("historique", "true"), jeton))
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(avec(post("/api/fichiers/" + second + "/retirer").contentType(MediaType.APPLICATION_JSON)
                .content("{\"motif\":\"court\"}"), jeton)).andExpect(status().isBadRequest());
        mockMvc.perform(avec(post("/api/fichiers/" + second + "/retirer").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motif\":\"Pièce déposée par erreur\"}"), jeton))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("RETIRE"));
        mockMvc.perform(avec(get("/api/fichiers/" + second), jeton)).andExpect(status().isNotFound());
        mockMvc.perform(avec(post("/api/fichiers/" + second + "/retirer").contentType(MediaType.APPLICATION_JSON)
                .content("{\"motif\":\"Pièce déposée par erreur\"}"), jeton)).andExpect(status().isConflict());
        assertThat(mongoTemplate.count(new Query(Criteria.where("proprietaire.id").is(article)), Fichier.class))
                .as("rien n'est supprimé").isEqualTo(2);
    }

    @Test
    void le_type_vient_de_la_signature_et_une_place_fixe_ne_passe_pas_par_l_api() throws Exception {
        String jeton = stock();
        byte[] faux = Arrays.copyOf(new byte[]{'M', 'Z', (byte) 0x90, 0}, 256);
        MvcResult r = deposer(jeton, TypeProprietaireFichier.ARTICLE, article, CategorieFichier.AUTRE, faux, 415);
        assertThat(r.getResponse().getContentAsString()).contains("TYPE_NON_ADMIS");
        MvcResult fixe = deposer(jeton, TypeProprietaireFichier.ARTICLE, article, CategorieFichier.PHOTO, PDF, 400);
        assertThat(fixe.getResponse().getContentAsString()).contains("CATEGORIE_NON_ADMISE");
    }

    @Test
    void le_perimetre_cache_le_dossier_d_un_employe_hors_de_ses_sites() throws Exception {
        Map<String, NiveauDroit> rh = Map.of("rh.dossierEmploye", NiveauDroit.SAISIE);
        String dansSites = jetonDe("fichiers.rh1@test.sn", rh);
        deposer(dansSites, TypeProprietaireFichier.DOSSIER_EMPLOYE, dossier, CategorieFichier.AUTRE, PDF, 201);

        Compte limite = compte("fichiers.rh2@test.sn", profilDeTest(rh, Set.of()));
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(limite.getId())),
                new Update().set("perimetre.siteIds", List.of("autre-site")), Compte.class);
        serviceDroits.invaliderTout();
        deposer(jeton(limite), TypeProprietaireFichier.DOSSIER_EMPLOYE, dossier, CategorieFichier.AUTRE, PDF, 404);
    }

    @Test
    void le_justificatif_suit_la_regle_de_sante_et_sa_lecture_va_au_journal() throws Exception {
        StockageFichiers.ResultatDepot depot = stockage.deposer(new ByteArrayInputStream(PDF), 0);
        Fichier f = mongoTemplate.save(Fichier.builder().stockageRef(depot.stockageRef()).nomOriginal("certificat.pdf")
                .mimeType(depot.mimeType()).taille(depot.taille()).sha256(depot.sha256())
                .proprietaire(new Fichier.Proprietaire(TypeProprietaireFichier.ABSENCE, absence))
                .emplacement("pieceJustificative").categorie(CategorieFichier.JUSTIFICATIF).statut(StatutFichier.ACTIF)
                .origine("SAISIE").creeLe(Instant.now()).build());

        String conges = jetonDe("fichiers.conges@test.sn", Map.of("rh.conges", NiveauDroit.TOUT));
        mockMvc.perform(avec(get("/api/fichiers/" + f.getId()), conges)).andExpect(status().isForbidden());

        long avant = mongoTemplate.count(new Query(Criteria.where("type").is(TypeEvenementAcces.CONSULTATION_FICHIER)), "journal_acces");
        // Périmètre des congés (route d'avant 1i) : la RH des congés voit toutes les absences.
        String absences = jetonDe("fichiers.absences@test.sn", Map.of("rh.absences", NiveauDroit.LECTURE,
                "rh.conges", NiveauDroit.VALIDATION));
        MvcResult lu = mockMvc.perform(avec(get("/api/fichiers/" + f.getId()), absences)).andExpect(status().isOk()).andReturn();
        assertThat(lu.getResponse().getContentAsByteArray()).isEqualTo(PDF);
        List<Document> journal = mongoTemplate.find(new Query(Criteria.where("type").is(TypeEvenementAcces.CONSULTATION_FICHIER))
                .with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "le")), Document.class, "journal_acces");
        assertThat(journal).hasSize((int) avant + 1);
        assertThat(journal.get(0).toJson()).contains(f.getId()).contains("JUSTIFICATIF").doesNotContain("certificat");
        // Le justificatif se dépose par l'absence, pas par l'API.
        deposer(absences, TypeProprietaireFichier.ABSENCE, absence, CategorieFichier.JUSTIFICATIF, PDF, 400);
    }

    @Test
    void rh_absences_seul_hors_perimetre_des_conges_ne_lit_pas_le_justificatif() throws Exception {
        StockageFichiers.ResultatDepot depot = stockage.deposer(new ByteArrayInputStream(PDF), 0);
        Fichier f = mongoTemplate.save(Fichier.builder().stockageRef(depot.stockageRef()).nomOriginal("certificat.pdf")
                .mimeType(depot.mimeType()).taille(depot.taille()).sha256(depot.sha256())
                .proprietaire(new Fichier.Proprietaire(TypeProprietaireFichier.ABSENCE, absence))
                .emplacement("pieceJustificative").categorie(CategorieFichier.JUSTIFICATIF).statut(StatutFichier.ACTIF)
                .origine("SAISIE").creeLe(Instant.now()).build());
        // rh.absences au plus haut niveau, sans être RH des congés ni Direction, et l'absence n'est ni la
        // sienne ni celle d'un subordonné : la route d'avant 1i refuse, le registre aussi.
        String absencesSeul = jetonDe("fichiers.absences.seul@test.sn", Map.of("rh.absences", NiveauDroit.TOUT));
        mockMvc.perform(avec(get("/api/temps-presences/absences/" + absence + "/justificatif"), absencesSeul))
                .andExpect(status().isForbidden());
        mockMvc.perform(avec(get("/api/fichiers/" + f.getId()), absencesSeul)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get("/api/fichiers").param("proprietaireType", "ABSENCE").param("proprietaireId", absence),
                absencesSeul)).andExpect(status().isForbidden());
    }

    @Test
    void les_pieces_des_sanctions_sont_reservees_aux_droits_des_sanctions() throws Exception {
        String rhSanctions = jetonDe("fichiers.sanctions@test.sn", Map.of("rh.sanctions", NiveauDroit.SAISIE));
        String piece = id(deposer(rhSanctions, TypeProprietaireFichier.SANCTION, sanction, CategorieFichier.PIECE_SANCTION, PDF, 201));
        String dossierRh = jetonDe("fichiers.dossier@test.sn", Map.of("rh.dossierEmploye", NiveauDroit.TOUT));
        mockMvc.perform(avec(get("/api/fichiers/" + piece), dossierRh)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get("/api/fichiers/" + piece), jetonDirectrice())).andExpect(status().isOk());
    }

    private static byte[] pdf() {
        byte[] b = new byte[4096];
        Arrays.fill(b, (byte) 'x');
        byte[] entete = "%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(entete, 0, b, 0, entete.length);
        return b;
    }
}
