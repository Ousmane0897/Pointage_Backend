package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1d-2, catégorie C : le nom d'un compte relié à une fiche vient de la fiche ({@code IdentiteComptes}).
 * Les affichages vivants suivent un renommage ; ce qui a déjà été écrit (journal d'audit, pièce validée)
 * garde le nom du moment. Les listes résolvent les fiches en une seule requête.
 */
class IdentiteComptesIT extends SecuriteITBase {

    private static final String DOSSIERS = "dossiers_employes";
    private static final String EMAIL = "identite.comptes@exemple.test";

    private String compteId;
    private String jeton;

    @BeforeEach
    void preparer() {
        nettoyer();
        mongoTemplate.getCollection(DOSSIERS).insertMany(List.of(
                fiche("ic-moussa", "IC-001", "Diop", "Moussa", "Responsable RH"),
                fiche("ic-externe", "IC-002", "Fiche", "Externe", "Consultant")));
        Compte c = compte(EMAIL, profilDeTest(Map.of(
                "parametres.utilisateurs", NiveauDroit.LECTURE,
                "terrain.sitesClients", NiveauDroit.SAISIE,
                "rh.calculBulletin", NiveauDroit.TOUT), Set.of()));
        // Compte relié dont les anciennes copies (« Test Compte ») sont encore présentes : la fiche l'emporte.
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(c.getId())),
                Update.update("employeId", "ic-moussa"), Compte.class);
        compteId = c.getId();
        jeton = jeton(mongoTemplate.findById(compteId, Compte.class));
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.getCollection(DOSSIERS).deleteMany(new Document("_id", new Document("$regex", "^ic-")));
        mongoTemplate.getCollection("comptes").deleteMany(new Document("identifiants.email", new Document("$regex", "^ic\\.")));
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("_id", new Document("$regex", "^ic-")));
        mongoTemplate.getCollection("bulletins_paie").deleteMany(new Document("employeId", "ic-moussa"));
        supprimerCompte(EMAIL);
    }

    private static Document fiche(String id, String matricule, String nom, String prenom, String poste) {
        return new Document("_id", id).append("matricule", matricule).append("nom", nom).append("prenom", prenom)
                .append("poste", poste).append("statut", "ACTIF").append("version", 0L);
    }

    private void renommerFiche(String prenom, String nom) {
        mongoTemplate.getCollection(DOSSIERS).updateOne(new Document("_id", "ic-moussa"),
                new Document("$set", new Document("prenom", prenom).append("nom", nom)));
        serviceDroits.invaliderTout();
    }

    @Test
    void le_renommage_de_la_fiche_change_la_liste_des_comptes_et_api_moi() throws Exception {
        mockMvc.perform(avec(get("/api/moi/droits"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.compte.prenom").value("Moussa"))
                .andExpect(jsonPath("$.compte.nomComplet").value("Moussa Diop"));
        mockMvc.perform(avec(get("/api/parametres/comptes/{id}", compteId), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Diop"))
                .andExpect(jsonPath("$.poste").value("Responsable RH"))
                .andExpect(jsonPath("$.matricule").value("IC-001"));

        renommerFiche("Moussa", "Diop-Sow");

        mockMvc.perform(avec(get("/api/moi/droits"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$.compte.nomComplet").value("Moussa Diop-Sow"));
        mockMvc.perform(avec(get("/api/parametres/comptes"), jeton)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + compteId + "')].nom").value("Diop-Sow"));
    }

    private void desactiverSite(String id) throws Exception {
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("_id", id).append("code", id.toUpperCase())
                .append("nom", "Site " + id).append("actif", true).append("version", 0L));
        mockMvc.perform(avec(post("/api/terrain/sites-clients/{id}/desactiver", id), jeton)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"fin de la prestation chez le client\"}"))
                .andExpect(status().isOk());
    }

    private String nomAudit(String siteId) {
        Document audit = mongoTemplate.findOne(new Query(Criteria.where("objetType").is("SITE_CLIENT").and("objetId").is(siteId)),
                Document.class, "journal_audit");
        assertThat(audit).as("entrée d'audit du site " + siteId).isNotNull();
        return audit.getString("nomInstantane");
    }

    private String validerBulletin() throws Exception {
        BulletinPaie b = mongoTemplate.save(BulletinPaie.builder().employeId("ic-moussa").matricule("IC-001")
                .nom("Diop").prenom("Moussa").statut(StatutBulletin.BROUILLON).build());
        mockMvc.perform(avec(put("/api/paie/bulletins/{id}/valider", b.getId()), jeton)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        return b.getId();
    }

    @Test
    void historique_fige_audit_et_piece_validee_gardent_le_nom_du_moment() throws Exception {
        desactiverSite("ic-site-avant");
        String bulletinAvant = validerBulletin();

        renommerFiche("Moussa", "Diop-Sow");

        desactiverSite("ic-site-apres");
        String bulletinApres = validerBulletin();

        assertThat(nomAudit("ic-site-avant")).isEqualTo("Moussa Diop");
        assertThat(nomAudit("ic-site-apres")).isEqualTo("Moussa Diop-Sow");
        assertThat(mongoTemplate.findById(bulletinAvant, BulletinPaie.class).getValidateurNom()).isEqualTo("Moussa Diop");
        assertThat(mongoTemplate.findById(bulletinApres, BulletinPaie.class).getValidateurNom()).isEqualTo("Moussa Diop-Sow");
    }

    private Compte autreCompte(String email, TypeCompte type, String employeId, boolean aRelier) {
        Compte c = compte(email);
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(c.getId())),
                new Update().set("type", type).set("employeId", employeId).set("aRelier", aRelier)
                        .set("prenom", "Propre").set("nom", "Nom-" + type).set("poste", "Poste du compte"), Compte.class);
        return mongoTemplate.findById(c.getId(), Compte.class);
    }

    @Test
    void comptes_a_relier_externes_et_techniques_gardent_leurs_champs() throws Exception {
        List<Compte> comptes = List.of(
                autreCompte("ic.arelier@exemple.test", TypeCompte.INTERNE, null, true),
                autreCompte("ic.externe@exemple.test", TypeCompte.EXTERNE, "ic-externe", false),
                autreCompte("ic.technique@exemple.test", TypeCompte.TECHNIQUE, null, false),
                autreCompte("ic.fichemorte@exemple.test", TypeCompte.INTERNE, "ic-disparue", false));
        for (Compte c : comptes) {
            mockMvc.perform(avec(get("/api/parametres/comptes/{id}", c.getId()), jeton)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.prenom").value("Propre"))
                    .andExpect(jsonPath("$.nom").value("Nom-" + c.getType()))
                    .andExpect(jsonPath("$.poste").value("Poste du compte"));
        }
    }

    @Test
    void la_liste_de_60_comptes_lit_les_fiches_en_une_seule_requete() throws Exception {
        List<Document> fiches = new ArrayList<>();
        List<Document> comptes = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            fiches.add(fiche("ic-f" + i, "IC-L" + i, "Nom" + i, "Prenom" + i, "Agent"));
            comptes.add(new Document("type", "INTERNE").append("employeId", "ic-f" + i).append("actif", true)
                    .append("identifiants", new Document("email", "ic.liste" + i + "@exemple.test"))
                    .append("profilIds", List.of()).append("version", 0L));
        }
        mongoTemplate.getCollection(DOSSIERS).insertMany(fiches);
        mongoTemplate.getCollection("comptes").insertMany(comptes);

        long lectures;
        try (CompteurRequetesMongo compteur = CompteurRequetesMongo.demarrer(mongoTemplate, DOSSIERS)) {
            mockMvc.perform(avec(get("/api/parametres/comptes"), jeton)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.matricule=='IC-L59')].nom").value("Nom59"));
            lectures = compteur.lectures();
        }
        // Une lecture pour le compte connecté (ses droits portent son nom), une seule pour toute la liste.
        assertThat(lectures).as("fiches des comptes lues en une seule requête").isEqualTo(2);
    }
}
