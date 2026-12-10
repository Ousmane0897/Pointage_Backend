package com.example.Pointage_Cleanic.referentiels;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Panneau « Cas à trancher » du Personnel (lot 1 / 1d) : {@code /api/gestion-personnel/rapprochements}.
 * Droits (LECTURE pour lire, VALIDATION pour décider), application des décisions (lien legacy,
 * téléphone rendu, libellé de site rattaché, doublons sans fusion) et garde-fous de la consigne du
 * 10/12 : une décision qui touche une fiche reliée à un compte DIRECTION ou ADMIN est réservée à
 * DIRECTION ; personne ne décide d'un cas qui touche sa propre fiche.
 */
class RapprochementFichesIT extends SecuriteITBase {

    private static final String BASE = "/api/gestion-personnel/rapprochements";
    private static final String DOSSIERS = "dossiers_employes";
    private static final Map<String, NiveauDroit> RH_VALIDATION = Map.of("rh.dossierEmploye", NiveauDroit.VALIDATION);

    @BeforeEach
    void preparer() {
        mongoTemplate.getCollection(DOSSIERS).drop();
        mongoTemplate.getCollection("archive_employes_complet").drop();
        mongoTemplate.getCollection("employes_complet").drop();
        mongoTemplate.getCollection("archive_employes").drop();
        mongoTemplate.getCollection("employes").drop();
        mongoTemplate.getCollection("sites_clients").deleteMany(new Document("_id", new Document("$regex", "^rf-")));
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("employeId").regex("^rf-")), Compte.class);
        serviceDroits.invaliderTout();
    }

    private void fiche(String id, Document extra) {
        Document d = new Document("_id", id).append("matricule", "M-" + id).append("nom", "Nom-" + id)
                .append("prenom", "Prenom-" + id).append("statut", "ACTIF").append("version", 0L);
        if (extra != null) {
            d.putAll(extra);
        }
        mongoTemplate.getCollection(DOSSIERS).insertOne(d);
    }

    private String cas(NatureRapprochement nature, String collection, String objetId, String motif, List<String> candidats) {
        return mongoTemplate.insert(Rapprochement.builder().nature(nature).collectionObjet(collection).objetId(objetId)
                .migrationId("essai").motif(motif).candidatsIds(new java.util.ArrayList<>(candidats))
                .statut(StatutRapprochement.A_TRAITER).creeLe(Instant.now()).build()).getId();
    }

    /** Compte relié à une fiche, avec ces profils. */
    private Compte compteRelie(String email, String ficheId, Profil... profils) {
        Compte c = compte(email, profils);
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(c.getId())), Update.update("employeId", ficheId), Compte.class);
        serviceDroits.invaliderTout();
        return mongoTemplate.findById(c.getId(), Compte.class);
    }

    private ResultActions decider(String jeton, String id, String corps) throws Exception {
        return mockMvc.perform(avec(post(BASE + "/{id}/decider", id), jeton).contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    @Test
    void lecture_avec_lecture_decision_avec_validation() throws Exception {
        String lecteur = jetonCompte("lecteur.cas@exemple.test", Map.of("rh.dossierEmploye", NiveauDroit.LECTURE), Set.of());
        String saisie = jetonCompte("saisie.cas@exemple.test", Map.of("rh.dossierEmploye", NiveauDroit.SAISIE), Set.of());
        String validateur = jetonCompte("validateur.cas@exemple.test", RH_VALIDATION, Set.of());
        String comptes = jetonCompte("comptes.cas@exemple.test", Map.of("parametres.utilisateurs", NiveauDroit.TOUT), Set.of());
        String corps = "{\"action\":\"IGNORER\",\"motif\":\"Essai des droits d'accès\"}";

        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(avec(get(BASE), jetonSansDroit())).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), comptes)).andExpect(status().isForbidden());
        mockMvc.perform(avec(get(BASE), lecteur)).andExpect(status().isOk());

        mockMvc.perform(post(BASE + "/inconnu/decider").contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isUnauthorized());
        for (String refuse : List.of(lecteur, saisie, comptes, jetonSansDroit())) {
            decider(refuse, "inconnu", corps).andExpect(status().isForbidden());
        }
        decider(validateur, "inconnu", corps).andExpect(status().isNotFound());
        // Un cas de compte n'est pas un cas du Personnel : 404
        String casCompte = cas(NatureRapprochement.COMPTE, "comptes", "rf-compte", "AUCUNE_FICHE", List.of());
        decider(validateur, casCompte, corps).andExpect(status().isNotFound());
    }

    @Test
    void decision_touchant_une_fiche_direction_ou_admin_reservee_a_direction() throws Exception {
        fiche("rf-dir", null);
        fiche("rf-adm", null);
        fiche("rf-a", null);
        compteRelie("dg.fiche@exemple.test", "rf-dir", profil(Profil.DIRECTION));
        compteRelie("admin.fiche@exemple.test", "rf-adm", profil(Profil.ADMIN));
        String doublonDir = cas(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, "DOUBLON_MATRICULE:rf-a", "DOUBLON_MATRICULE", List.of("rf-a", "rf-dir"));
        String doublonAdm = cas(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, "DOUBLON_NOM_NAISSANCE:rf-a", "DOUBLON_NOM_NAISSANCE", List.of("rf-a", "rf-adm"));
        mongoTemplate.getCollection("archive_employes_complet").insertOne(new Document("_id", "rf-leg").append("nom", "X").append("prenom", "Y"));
        String legacy = cas(NatureRapprochement.FICHE_LEGACY, "employes_complet", "rf-leg", "ORPHELIN", List.of());

        String validateurRh = jetonCompte("validateur.dir.cas@exemple.test", RH_VALIDATION, Set.of());
        mockMvc.perform(avec(get(BASE + "/{id}", doublonDir), validateurRh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.fiches[?(@.id=='rf-dir')].compteReserve").value(true));
        decider(validateurRh, doublonDir, "{\"action\":\"DISTINCTS\",\"motif\":\"Deux personnes différentes\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("RESERVE_DIRECTION"));
        decider(validateurRh, doublonAdm, "{\"action\":\"MEME_PERSONNE\",\"cibleId\":\"rf-a\",\"motif\":\"Même personne, fiche rf-a gardée\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("RESERVE_DIRECTION"));
        decider(validateurRh, legacy, "{\"action\":\"LIER\",\"cibleId\":\"rf-dir\",\"motif\":\"Fiche legacy de la Directrice\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("RESERVE_DIRECTION"));
        assertThat(mongoTemplate.findById(doublonDir, Rapprochement.class).getStatut()).isEqualTo(StatutRapprochement.A_TRAITER);

        // Un compte DIRECTION qui a aussi VALIDATION sur rh.dossierEmploye tranche
        String direction = jeton(compte("direction.rh.cas@exemple.test", profil(Profil.DIRECTION), profilDeTest(RH_VALIDATION, Set.of())));
        decider(direction, doublonDir, "{\"action\":\"DISTINCTS\",\"motif\":\"Deux personnes différentes\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("TRAITE"))
                .andExpect(jsonPath("$.decision.action").value("DISTINCTS"));
        assertThat(mongoTemplate.getCollection(DOSSIERS).countDocuments()).as("aucune fusion").isEqualTo(3);
    }

    @Test
    void personne_ne_tranche_un_cas_qui_touche_sa_propre_fiche() throws Exception {
        fiche("rf-moi", null);
        fiche("rf-b", null);
        Compte moi = compteRelie("moi.cas@exemple.test", "rf-moi", profilDeTest(RH_VALIDATION, Set.of()));
        String doublon = cas(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, "DOUBLON_MATRICULE:rf-b", "DOUBLON_MATRICULE", List.of("rf-b", "rf-moi"));
        decider(jeton(moi), doublon, "{\"action\":\"DISTINCTS\",\"motif\":\"Je tranche mon propre doublon\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("AUTO_MODIFICATION"));
        // Même un compte DIRECTION (une fiche n'a qu'un compte : le premier est retiré)
        supprimerCompte("moi.cas@exemple.test");
        Compte dir = compteRelie("moi.dir.cas@exemple.test", "rf-moi", profil(Profil.DIRECTION), profilDeTest(RH_VALIDATION, Set.of()));
        decider(jeton(dir), doublon, "{\"action\":\"DISTINCTS\",\"motif\":\"Je tranche mon propre doublon\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("AUTO_MODIFICATION"));
    }

    @Test
    void decisions_appliquees_sans_fusion() throws Exception {
        String rh = jetonCompte("rh.applique.cas@exemple.test", RH_VALIDATION, Set.of());
        // Fiche legacy (archivée par la 0033) liée à une fiche : id historique et champs vides complétés
        fiche("rf-l", null);
        mongoTemplate.getCollection("archive_employes_complet").insertOne(new Document("_id", "rf-leg2")
                .append("nom", "Nom-rf-l").append("prenom", "Prenom-rf-l").append("adresse", "Dakar"));
        String legacy = cas(NatureRapprochement.FICHE_LEGACY, "employes_complet", "rf-leg2", "ORPHELIN", List.of());
        mockMvc.perform(avec(get(BASE).param("nature", "FICHE_LEGACY"), rh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].objet.nom").value("Nom-rf-l"));
        decider(rh, legacy, "{\"action\":\"LIER\",\"cibleId\":\"absente\",\"motif\":\"Fiche qui n'existe pas\"}")
                .andExpect(status().isNotFound());
        decider(rh, legacy, "{\"action\":\"DISTINCTS\",\"motif\":\"Action d'un autre type de cas\"}")
                .andExpect(status().isBadRequest());
        decider(rh, legacy, "{\"action\":\"LIER\",\"cibleId\":\"rf-l\",\"motif\":\"Même personne, vérifié\"}")
                .andExpect(status().isOk());
        Document l = mongoTemplate.findById("rf-l", Document.class, DOSSIERS);
        assertThat(l.getList("idsHistoriques", String.class)).containsExactly("employes_complet:rf-leg2");
        assertThat(l.getString("adresse")).isEqualTo("Dakar");
        assertThat(mongoTemplate.exists(new Query(Criteria.where("objetId").is(legacy).and("objetType").is("Rapprochement")), EntreeAudit.class)).isTrue();
        decider(rh, legacy, "{\"action\":\"IGNORER\",\"motif\":\"Second essai sur le même cas\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("DEJA_TRANCHE"));

        // Téléphone en double rendu à une fiche du groupe
        fiche("rf-t1", new Document("telephoneOrigine", "77 123 45 67"));
        fiche("rf-t2", new Document("telephoneOrigine", "771234567"));
        String tel = cas(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, "TELEPHONE_EN_DOUBLE:rf-t1", "TELEPHONE_EN_DOUBLE", List.of("rf-t1", "rf-t2"));
        decider(rh, tel, "{\"action\":\"DISTINCTS\",\"motif\":\"Pas une action du téléphone\"}").andExpect(status().isBadRequest());
        decider(rh, tel, "{\"action\":\"LIER\",\"cibleId\":\"rf-l\",\"motif\":\"Fiche hors du groupe\"}").andExpect(status().isBadRequest());
        decider(rh, tel, "{\"action\":\"LIER\",\"cibleId\":\"rf-t1\",\"motif\":\"Le numéro est celui de rf-t1\"}").andExpect(status().isOk());
        assertThat(mongoTemplate.findById("rf-t1", Document.class, DOSSIERS).getString("telephone")).isEqualTo("+221771234567");
        assertThat(mongoTemplate.findById("rf-t1", Document.class, DOSSIERS).get("telephoneOrigine")).isNull();
        assertThat(mongoTemplate.findById("rf-t2", Document.class, DOSSIERS).get("telephone")).isNull();

        // Doublon probable : MEME_PERSONNE sans fusion
        fiche("rf-d1", null);
        fiche("rf-d2", null);
        String doublon = cas(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, "DOUBLON_MATRICULE:rf-d1", "DOUBLON_MATRICULE", List.of("rf-d1", "rf-d2"));
        decider(rh, doublon, "{\"action\":\"MEME_PERSONNE\",\"motif\":\"Même personne, sans cible\"}").andExpect(status().isBadRequest());
        decider(rh, doublon, "{\"action\":\"MEME_PERSONNE\",\"cibleId\":\"rf-d1\",\"motif\":\"Même personne, rf-d1 gardée\"}").andExpect(status().isOk());
        assertThat(mongoTemplate.findById("rf-d2", Document.class, DOSSIERS)).as("aucune fusion ni suppression").isNotNull();

        // Libellé de site rattaché à un site : l'affectation reçoit le siteId
        mongoTemplate.getCollection("sites_clients").insertOne(new Document("_id", "rf-s1").append("code", "RF1").append("nom", "Site RF").append("actif", true));
        fiche("rf-af", new Document("affectations", List.of(new Document("site", "Ancien Libellé"))));
        String cle = Normalisation.texte("Ancien Libellé");
        String site = cas(NatureRapprochement.SITE_LIBELLE, "libelles_sites", cle, "SITE_INCONNU", List.of());
        mockMvc.perform(avec(get(BASE + "/{id}", site), rh)).andExpect(status().isOk()).andExpect(jsonPath("$.fichesConcernees").value(1));
        decider(rh, site, "{\"action\":\"LIER\",\"cibleId\":\"rf-s1\",\"motif\":\"Ancien nom du site RF\"}").andExpect(status().isOk());
        Document af = mongoTemplate.findById("rf-af", Document.class, DOSSIERS);
        assertThat(af.getList("affectations", Document.class).get(0).getString("siteId")).isEqualTo("rf-s1");
    }
}
