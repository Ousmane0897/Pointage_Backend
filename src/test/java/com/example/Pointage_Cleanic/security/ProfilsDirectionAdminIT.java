package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Profils DIRECTION et ADMIN et garde-fous (lot 1 / 1g, D9, décisions du 01/12) :
 * <ul>
 *   <li>ADMIN gère comptes et profils mais reçoit 403 sur toute route métier ;</li>
 *   <li>DIRECTION lit tout et ne fait pas la saisie courante (elle garde ses décisions :
 *       {@code MigrationDirectriceIT}) ;</li>
 *   <li>la Directrice crée un compte depuis une fiche du Personnel, ou un accès EXTERNE daté, et lui
 *       attribue puis retire ADMIN ;</li>
 *   <li>un ADMIN désigné ne peut attribuer ni ADMIN ni DIRECTION (403 {@code RESERVE_DIRECTION}) ;</li>
 *   <li>un compte ne modifie pas ses propres droits (403 {@code AUTO_MODIFICATION}) ;</li>
 *   <li>désactiver le dernier compte DIRECTION actif, ou lui retirer ce profil : 409
 *       {@code DERNIERE_DIRECTION} ; désactiver le profil DIRECTION : 409 ;</li>
 *   <li>chaque changement de droit va au journal des accès.</li>
 * </ul>
 */
class ProfilsDirectionAdminIT extends SecuriteITBase {

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.Pointage_Cleanic.services.comptes.IdentiteComptes identiteComptes;

    static final String FICHE = "fiche-recrue-1g";
    static final String EMAIL_RECRUE = "recrue.1g@cleanic.sn";

    @BeforeEach
    void fiche() {
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").is(EMAIL_RECRUE)), Compte.class);
        mongoTemplate.remove(new Query(Criteria.where("employeId").is(FICHE)), Compte.class);
        mongoTemplate.getCollection("dossiers_employes").deleteMany(new Document("_id", FICHE));
        mongoTemplate.getCollection("dossiers_employes").insertOne(new Document("_id", FICHE)
                .append("matricule", "M-1G-001").append("nom", "Recrue").append("prenom", "Awa")
                .append("email", EMAIL_RECRUE).append("poste", "Assistante").append("statut", "ACTIF"));
    }

    private MockHttpServletResponse envoyer(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                                            String jeton, Object corps) throws Exception {
        return mockMvc.perform(avec(req, jeton).contentType(MediaType.APPLICATION_JSON)
                .content(corps == null ? "{}" : objectMapper.writeValueAsString(corps))).andReturn().getResponse();
    }

    private String creerDepuisLaFiche(String jeton) throws Exception {
        MockHttpServletResponse r = envoyer(post("/api/parametres/comptes"), jeton,
                Map.of("type", "INTERNE", "employeId", FICHE, "motDePasseInitial", "Provisoire-1"));
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
        return objectMapper.readTree(r.getContentAsString()).get("id").asText();
    }

    @Test
    void admin_gere_les_comptes_mais_aucune_route_metier() throws Exception {
        String admin = jetonAdmin();
        assertThat(mockMvc.perform(avec(get("/api/parametres/comptes"), admin)).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mockMvc.perform(avec(get("/api/parametres/profils"), admin)).andReturn().getResponse().getStatus()).isEqualTo(200);
        for (String route : List.of("/api/stock/produits", "/api/gestion-personnel/employes", "/api/terrain/sites-clients",
                "/api/paie/grille-salariale", "/api/production-chimie/formulations")) {
            assertThat(mockMvc.perform(avec(get(route), admin)).andReturn().getResponse().getStatus()).as(route).isEqualTo(403);
        }
    }

    @Test
    void direction_lit_tout_sans_saisie_courante() throws Exception {
        String direction = jeton(compte("direction.seule@cleanic.sn", profil(Profil.DIRECTION)));
        for (String route : List.of("/api/stock/produits", "/api/gestion-personnel/employes", "/api/terrain/sites-clients",
                "/api/paie/grille-salariale")) {
            assertThat(mockMvc.perform(avec(get(route), direction)).andReturn().getResponse().getStatus()).as(route).isEqualTo(200);
        }
        assertThat(envoyer(post("/api/paie/grille-salariale"), direction, Map.of("code", "X1G")).getStatus())
                .as("saisie courante de la grille").isEqualTo(403);
        // CDC §13.1 : Paramètres et accès « réservé à la Direction (ou à un administrateur) » : DIRECTION lit
        // les comptes (LECTURE partout) mais ne les crée pas sans ADMIN.
        assertThat(mockMvc.perform(avec(get("/api/parametres/comptes"), direction)).andReturn().getResponse().getStatus())
                .isEqualTo(200);
        assertThat(envoyer(post("/api/parametres/comptes"), direction,
                Map.of("type", "INTERNE", "employeId", FICHE, "motDePasseInitial", "Provisoire-1")).getStatus())
                .as("sans ADMIN, pas de création de compte").isEqualTo(403);
    }

    @Test
    void la_directrice_cree_un_compte_depuis_une_fiche_et_lui_attribue_puis_retire_admin() throws Exception {
        String directrice = jetonDirectrice();
        String id = creerDepuisLaFiche(directrice);

        Compte cree = mongoTemplate.findById(id, Compte.class);
        assertThat(cree.getPrenom()).as("identité jamais recopiée sur le compte (1d-2)").isNull();
        assertThat(identiteComptes.de(cree).prenom()).as("identité lue dans la fiche, jamais ressaisie").isEqualTo("Awa");
        assertThat(cree.email()).isEqualTo(EMAIL_RECRUE);
        assertThat(cree.isMustChangePassword()).isTrue();

        String admin = profil(Profil.ADMIN).getId();
        MockHttpServletResponse attribue = envoyer(put("/api/parametres/comptes/{id}", id), directrice, Map.of("profilIds", List.of(admin)));
        assertThat(attribue.getStatus()).as(attribue.getContentAsString()).isEqualTo(200);
        assertThat(mongoTemplate.findById(id, Compte.class).getProfilIds()).containsExactly(admin);

        MockHttpServletResponse retire = envoyer(put("/api/parametres/comptes/{id}", id), directrice, Map.of("profilIds", List.of()));
        assertThat(retire.getStatus()).isEqualTo(200);
        assertThat(mongoTemplate.findById(id, Compte.class).getProfilIds()).isEmpty();

        assertThat(mongoTemplate.find(new Query(Criteria.where("compteId").is(id)), EntreeAcces.class))
                .extracting(EntreeAcces::getType).map(Enum::name)
                .contains("CREATION_COMPTE", "MODIFICATION_DROITS");
        assertThat(envoyer(post("/api/parametres/comptes"), directrice,
                Map.of("type", "INTERNE", "employeId", FICHE, "motDePasseInitial", "Provisoire-1")).getStatus())
                .as("une fiche, un compte").isEqualTo(409);
    }

    @Test
    void compte_interne_depuis_une_fiche_sans_email_refuse_sans_adresse_dans_la_requete() throws Exception {
        // Règle du 16/12 : l'e-mail d'une fiche est facultatif ; il reste obligatoire pour un compte INTERNE.
        mongoTemplate.getCollection("dossiers_employes").updateOne(new Document("_id", FICHE),
                new Document("$unset", new Document("email", "")));
        String directrice = jetonDirectrice();
        MockHttpServletResponse refus = envoyer(post("/api/parametres/comptes"), directrice,
                Map.of("type", "INTERNE", "employeId", FICHE, "motDePasseInitial", "Provisoire-1"));
        assertThat(refus.getStatus()).as(refus.getContentAsString()).isEqualTo(400);
        assertThat(refus.getContentAsString()).contains("Adresse e-mail obligatoire");
        assertThat(mongoTemplate.find(new Query(Criteria.where("employeId").is(FICHE)), Compte.class)).isEmpty();

        MockHttpServletResponse cree = envoyer(post("/api/parametres/comptes"), directrice, Map.of("type", "INTERNE",
                "employeId", FICHE, "email", EMAIL_RECRUE, "motDePasseInitial", "Provisoire-1"));
        assertThat(cree.getStatus()).as("adresse donnée à la création du compte").isEqualTo(201);
    }

    @Test
    void acces_externe_avec_date_de_fin_obligatoire() throws Exception {
        String directrice = jetonDirectrice();
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").is("auditeur.1g@cabinet.test")), Compte.class);
        assertThat(envoyer(post("/api/parametres/comptes"), directrice, Map.of("type", "EXTERNE",
                "email", "auditeur.1g@cabinet.test", "nom", "Cabinet", "motDePasseInitial", "Provisoire-1")).getStatus())
                .as("sans date de fin").isEqualTo(400);
        MockHttpServletResponse r = envoyer(post("/api/parametres/comptes"), directrice, Map.of("type", "EXTERNE",
                "email", "auditeur.1g@cabinet.test", "nom", "Cabinet",
                "dateExpiration", LocalDate.now().plusMonths(3).toString(), "motDePasseInitial", "Provisoire-1"));
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
        assertThat(r.getContentAsString()).contains("\"type\":\"EXTERNE\"");
    }

    @Test
    void un_admin_designe_n_attribue_ni_admin_ni_direction() throws Exception {
        String directrice = jetonDirectrice();
        String id = creerDepuisLaFiche(directrice);
        String admin = jetonAdmin();

        MockHttpServletResponse r1 = envoyer(put("/api/parametres/comptes/{id}", id), admin,
                Map.of("profilIds", List.of(profil(Profil.ADMIN).getId())));
        assertThat(r1.getStatus()).isEqualTo(403);
        assertThat(r1.getContentAsString()).contains("RESERVE_DIRECTION");
        assertThat(envoyer(put("/api/parametres/comptes/{id}", id), admin,
                Map.of("profilIds", List.of(profil(Profil.DIRECTION).getId()))).getStatus()).isEqualTo(403);
        assertThat(envoyer(put("/api/parametres/comptes/{id}", id), admin,
                Map.of("profilIds", List.of(profil("SUPERVISEUR_TERRAIN").getId()))).getStatus())
                .as("un profil sans droit sensible reste attribuable").isEqualTo(200);
    }

    @Test
    void un_compte_ne_modifie_pas_ses_propres_droits() throws Exception {
        String directrice = jetonDirectrice();
        Compte moi = mongoTemplate.findOne(new Query(Criteria.where("identifiants.email").is("directrice.test@cleanic.sn")), Compte.class);
        MockHttpServletResponse r = envoyer(put("/api/parametres/comptes/{id}", moi.getId()), directrice,
                Map.of("profilIds", List.of(profil(Profil.ADMIN).getId())));
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(r.getContentAsString()).contains("AUTO_MODIFICATION");
    }

    @Test
    void il_reste_toujours_un_compte_direction_actif() throws Exception {
        String admin = jetonAdmin();
        Compte directrice = compte("seule.direction@cleanic.sn", profil(Profil.DIRECTION), profil(Profil.ADMIN));
        // Seule DIRECTION active : les autres comptes DIRECTION des tests sont désactivés pour ce cas.
        String idDirection = profil(Profil.DIRECTION).getId();
        mongoTemplate.updateMulti(new Query(Criteria.where("profilIds").is(idDirection).and("_id").ne(directrice.getId())),
                new Update().set("actif", false), Compte.class);
        serviceDroits.invaliderTout();
        try {
            MockHttpServletResponse desactiver = envoyer(post("/api/parametres/comptes/{id}/desactiver", directrice.getId()),
                    admin, Map.of("motif", "Départ en retraite de la Directrice"));
            assertThat(desactiver.getStatus()).isEqualTo(409);
            assertThat(desactiver.getContentAsString()).contains("DERNIERE_DIRECTION");

            MockHttpServletResponse retirer = envoyer(put("/api/parametres/comptes/{id}", directrice.getId()), admin,
                    Map.of("profilIds", List.of(profil(Profil.ADMIN).getId())));
            assertThat(retirer.getStatus()).isEqualTo(409);

            MockHttpServletResponse profil = envoyer(post("/api/parametres/profils/{id}/desactiver", idDirection), admin, null);
            assertThat(profil.getStatus()).as("le profil DIRECTION ne se désactive pas").isEqualTo(409);
            assertThat(profil.getContentAsString()).contains("DERNIERE_DIRECTION");
        } finally {
            mongoTemplate.updateMulti(new Query(Criteria.where("profilIds").is(idDirection)),
                    new Update().set("actif", true), Compte.class);
            serviceDroits.invaliderTout();
        }
    }
}
