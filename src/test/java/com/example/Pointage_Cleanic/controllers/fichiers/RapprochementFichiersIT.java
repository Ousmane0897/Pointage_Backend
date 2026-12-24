package com.example.Pointage_Cleanic.controllers.fichiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.FichiersGridFsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Écran commun « Fichiers à vérifier » (lot 1 / 1i, Q4, migration 0055), sécurité active : 401 sans
 * jeton ; chaque compte ne voit que les fichiers qu'il peut lire (le justificatif, donnée de santé,
 * reste à la RH des absences, dans le périmètre des congés) ; décider exige VALIDATION sur le module du propriétaire (403 sinon) ;
 * RETIRER rend le fichier non servi (sa route répond 404) sans rien supprimer, tracé au journal
 * d'audit ; un cas tranché ne se retranche pas (409) ; motif court refusé (400).
 */
class RapprochementFichiersIT extends SecuriteITBase {

    private static final String RACINE = "/api/fichiers/rapprochements";

    @Autowired private FichiersGridFsMigration migration;

    private final List<String[]> crees = new ArrayList<>();
    private String article;
    private String absence;
    private String fichierArticle;
    private String fichierJustificatif;

    private String inserer(String collection, Document doc) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(collection).insertOne(doc.append("_id", id));
        crees.add(new String[]{collection, id.toHexString()});
        return id.toHexString();
    }

    @BeforeEach
    void jeu() {
        migration.executer(Map.of()); // restes d'autres classes de test
        byte[] inconnu = new byte[300];
        new Random(7).nextBytes(inconnu);
        inconnu[0] = 0x13;
        article = inserer("articles", new Document("code", "RFV-ART").append("nom", "Article à vérifier").append("version", 0L)
                .append("actif", true).append("photo", new Binary(inconnu)).append("photoMimeType", "image/png"));
        byte[] executable = Arrays.copyOf(new byte[]{'M', 'Z', (byte) 0x90, 0}, 128);
        String dossier = inserer("dossiers_employes", new Document("matricule", "RFV-01").append("nom", "Verif").append("version", 0L));
        absence = inserer("rh_absences", new Document("employeId", dossier).append("pieceJustificative",
                new Document("id", "pj").append("nom", "justif.exe").append("mimeType", "application/pdf")
                        .append("data", new Binary(executable))));
        migration.executer(Map.of());
        fichierArticle = fichierDe(article).getId();
        fichierJustificatif = fichierDe(absence).getId();
    }

    @AfterEach
    void nettoyer() {
        List<String> ids = crees.stream().map(c -> c[1]).toList();
        for (String[] c : crees) {
            mongoTemplate.getCollection(c[0]).deleteOne(new Document("_id", new ObjectId(c[1])));
        }
        mongoTemplate.remove(new Query(Criteria.where("nature").is(NatureRapprochement.FICHIER_A_VERIFIER)
                .and("objetId").in(fichierArticle, fichierJustificatif)), Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("proprietaire.id").in(ids)), Fichier.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(FichiersGridFsMigration.ID)), RapportMigration.COLLECTION);
        crees.clear();
    }

    private Fichier fichierDe(String proprietaire) {
        return mongoTemplate.findOne(new Query(Criteria.where("proprietaire.id").is(proprietaire)), Fichier.class);
    }

    private JsonNode liste(String jeton) throws Exception {
        return objectMapper.readTree(mockMvc.perform(avec(get(RACINE), jeton)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private JsonNode casDe(JsonNode liste, String fichierId) {
        for (JsonNode n : liste) {
            if (fichierId.equals(n.get("fichierId").asText())) {
                return n;
            }
        }
        return null;
    }

    private String decision(String action, String motif) {
        return "{\"action\":\"" + action + "\",\"motif\":\"" + motif + "\"}";
    }

    @Test
    void sans_jeton_401() throws Exception {
        mockMvc.perform(get(RACINE)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(RACINE + "/x/decider").contentType(MediaType.APPLICATION_JSON)
                .content(decision("CONSERVER", "Fichier vérifié à l'écran"))).andExpect(status().isUnauthorized());
    }

    @Test
    void chacun_ne_voit_que_les_fichiers_qu_il_peut_lire() throws Exception {
        String stockLecture = jetonCompte("rfv.stock.lecture@test.sn", Map.of("stock.catalogue", NiveauDroit.LECTURE), Set.of());
        JsonNode vus = liste(stockLecture);
        JsonNode casArticle = casDe(vus, fichierArticle);
        assertThat(casArticle).isNotNull();
        assertThat(casArticle.get("motif").asText()).isEqualTo(FichiersGridFsMigration.TYPE_INCONNU);
        assertThat(casArticle.get("peutDecider").asBoolean()).as("LECTURE : pas de décision").isFalse();
        assertThat(casArticle.get("url").asText()).isEqualTo("/api/fichiers/" + fichierArticle);
        assertThat(casDe(vus, fichierJustificatif)).as("justificatif hors du Stock").isNull();

        String conges = jetonCompte("rfv.conges@test.sn", Map.of("rh.conges", NiveauDroit.LECTURE), Set.of());
        assertThat(casDe(liste(conges), fichierJustificatif)).as("santé : réservée à la RH des absences").isNull();
        String absencesSeul = jetonCompte("rfv.absences.seul@test.sn", Map.of("rh.absences", NiveauDroit.TOUT), Set.of());
        assertThat(casDe(liste(absencesSeul), fichierJustificatif)).as("hors du périmètre des congés").isNull();

        String rh = jetonCompte("rfv.rh@test.sn", Map.of("rh.absences", NiveauDroit.VALIDATION,
                "rh.conges", NiveauDroit.VALIDATION), Set.of());
        JsonNode casJustif = casDe(liste(rh), fichierJustificatif);
        assertThat(casJustif).isNotNull();
        assertThat(casJustif.get("motif").asText()).isEqualTo(FichiersGridFsMigration.TYPE_NON_ADMIS);
        assertThat(casJustif.get("peutDecider").asBoolean()).isTrue();
        assertThat(casDe(liste(rh), fichierArticle)).as("article hors de la RH").isNull();
    }

    @Test
    void decider_exige_validation_puis_retirer_ne_sert_plus_le_fichier_sans_le_supprimer() throws Exception {
        String id = mongoTemplate.findOne(new Query(Criteria.where("objetId").is(fichierArticle)), Rapprochement.class).getId();
        String saisie = jetonCompte("rfv.stock.saisie@test.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of());
        mockMvc.perform(avec(post(RACINE + "/" + id + "/decider").contentType(MediaType.APPLICATION_JSON)
                .content(decision("RETIRER", "Photo illisible, à refaire")), saisie)).andExpect(status().isForbidden());

        String validation = jetonCompte("rfv.stock.validation@test.sn", Map.of("stock.catalogue", NiveauDroit.VALIDATION), Set.of());
        mockMvc.perform(avec(post(RACINE + "/" + id + "/decider").contentType(MediaType.APPLICATION_JSON)
                .content(decision("RETIRER", "court")), validation)).andExpect(status().isBadRequest());
        mockMvc.perform(avec(get("/api/stock/produits/" + article + "/photo"), validation)).andExpect(status().isOk());

        JsonNode tranche = objectMapper.readTree(mockMvc.perform(avec(post(RACINE + "/" + id + "/decider")
                        .contentType(MediaType.APPLICATION_JSON).content(decision("RETIRER", "Photo illisible, à refaire")),
                        validation)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(tranche.get("statut").asText()).isEqualTo(StatutRapprochement.TRAITE.name());
        assertThat(tranche.get("statutFichier").asText()).isEqualTo(StatutFichier.RETIRE.name());
        assertThat(tranche.get("decision").get("action").asText()).isEqualTo("RETIRER");

        Fichier f = mongoTemplate.findById(fichierArticle, Fichier.class);
        assertThat(f.getStatut()).isEqualTo(StatutFichier.RETIRE);
        assertThat(f.getMotifRetrait()).isEqualTo("Photo illisible, à refaire");
        assertThat(f.getRetireParCompteId()).isNotNull();
        mockMvc.perform(avec(get("/api/stock/produits/" + article + "/photo"), validation)).andExpect(status().isNotFound());
        assertThat(mongoTemplate.getCollection("articles").find(new Document("_id", new ObjectId(article))).first().get("photo"))
                .as("octets laissés en place (phase 2)").isNotNull();
        assertThat(mongoTemplate.getCollection(JournalAudit.COLLECTION).countDocuments(new Document("objetType", "Fichier")
                .append("objetId", fichierArticle))).isEqualTo(1);
        assertThat(mongoTemplate.getCollection(JournalAudit.COLLECTION).countDocuments(new Document("objetType", "Rapprochement")
                .append("objetId", id))).isEqualTo(1);

        mockMvc.perform(avec(post(RACINE + "/" + id + "/decider").contentType(MediaType.APPLICATION_JSON)
                .content(decision("CONSERVER", "Finalement conservé")), validation)).andExpect(status().isConflict());
    }

    @Test
    void conserver_garde_le_fichier_servi() throws Exception {
        String id = mongoTemplate.findOne(new Query(Criteria.where("objetId").is(fichierJustificatif)), Rapprochement.class).getId();
        String rh = jetonCompte("rfv.rh.decision@test.sn", Map.of("rh.absences", NiveauDroit.VALIDATION,
                "rh.conges", NiveauDroit.VALIDATION), Set.of());
        mockMvc.perform(avec(post(RACINE + "/" + id + "/decider").contentType(MediaType.APPLICATION_JSON)
                .content(decision("CONSERVER", "Justificatif vérifié avec l'agent")), rh)).andExpect(status().isOk());
        assertThat(mongoTemplate.findById(fichierJustificatif, Fichier.class).getStatut()).isEqualTo(StatutFichier.ACTIF);
        mockMvc.perform(avec(get("/api/fichiers/" + fichierJustificatif), rh)).andExpect(status().isOk());
        assertThat(casDe(liste(rh), fichierJustificatif)).as("plus à traiter").isNull();
    }
}
