package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.Enum.rapprochements.StatutRapprochement;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.audit.EntreeAudit;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code RapprochementComptesIT} du plan (lot 1 / 1d, B6) : migration 0034 sur un jeu construit
 * (ordre des critères matricule, e-mail, téléphone ; plusieurs fiches ; fiche déjà liée ; critères
 * contradictoires ; aucune fiche, Directrice comprise), décision du fichier, rejeu sans effet ; puis
 * décisions prises à l'écran ({@code /api/parametres/rapprochements/comptes}) et leurs garde-fous.
 *
 * <p>Rapport produit sur le jeu : {@code build/rapports-1d/migration-0034.txt}.
 */
class RapprochementComptesIT extends SecuriteITBase {

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.Pointage_Cleanic.services.comptes.IdentiteComptes identiteComptes;

    private static final String DOSSIERS = "dossiers_employes";
    private static final String BASE = "/api/parametres/rapprochements/comptes";
    private static final Map<String, NiveauDroit> VALIDATEUR = Map.of("parametres.utilisateurs", NiveauDroit.VALIDATION);

    @Autowired
    private ComptesRapprochementMigration migration;

    @BeforeEach
    void preparer() {
        mongoTemplate.getCollection(DOSSIERS).drop();
        mongoTemplate.getCollection("archive_utilisateur").drop();
        mongoTemplate.dropCollection(Rapprochement.class);
        mongoTemplate.remove(new Query(Criteria.where("aRelier").is(true)), Compte.class);
        mongoTemplate.remove(new Query(Criteria.where("_id").regex("^rk-")), Compte.class);
        mongoTemplate.remove(new Query(Criteria.where("migrationId").is(ComptesRapprochementMigration.ID)), RapportMigration.COLLECTION);
        serviceDroits.invaliderTout();
    }

    private void fiche(String id, String matricule, String email, String telephone) {
        Document d = new Document("_id", id).append("matricule", matricule).append("nom", "Nom-" + id)
                .append("prenom", "Prenom-" + id).append("poste", "Poste-" + id).append("statut", "ACTIF").append("version", 0L);
        if (email != null) {
            d.append("email", email);
        }
        if (telephone != null) {
            d.append("telephone", telephone);
        }
        mongoTemplate.getCollection(DOSSIERS).insertOne(d);
    }

    private Compte compteARelier(String id, String email, String telephone, String... profilIds) {
        return mongoTemplate.save(Compte.builder()
                .id(id)
                .type(TypeCompte.INTERNE)
                .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(email, telephone))
                .prenom("Ancien").nom("Compte")
                .motDePasseHash("x")
                .profilIds(new ArrayList<>(List.of(profilIds)))
                .perimetre(new Compte.Perimetre())
                .actif(true)
                .mustChangePassword(true)
                .aRelier(true)
                .creeLe(Instant.now())
                .build());
    }

    private void jeu() {
        fiche("f1", "R1", null, null);
        fiche("f2", "R2", "dup@exemple.test", null);
        fiche("f3", "R3", "dup@exemple.test", null);
        fiche("f4", "R4", null, "+221771000004");
        fiche("f5", "R5", "lie@exemple.test", null);
        fiche("f6", "R6", "contra@exemple.test", null);
        fiche("f7", "R7", null, "+221771000007");
        fiche("f8", "R8", null, null);
        fiche("f9", "R9", "Awa.Ndiaye@Exemple.test", null);
        // f5 porte déjà un compte
        mongoTemplate.save(Compte.builder().id("rk-deja").type(TypeCompte.INTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants("deja.lie@exemple.test", null)).employeId("f5")
                .perimetre(new Compte.Perimetre()).actif(true).creeLe(Instant.now()).build());
        // l'ancien document utilisateur de rk-1 portait un matricule
        mongoTemplate.getCollection("archive_utilisateur").insertOne(new Document("_id", "rk-1").append("matricule", "R1"));

        compteARelier("rk-1", "sans.fiche.1@exemple.test", null);              // matricule → f1
        compteARelier("rk-2", "awa.ndiaye@exemple.test", null);                // e-mail normalisé → f9
        compteARelier("rk-3", "dup@exemple.test", null);                       // FICHES_MULTIPLES
        compteARelier("rk-4", "sans.fiche.4@exemple.test", "77 100 00 04");    // téléphone → f4
        compteARelier("rk-5", "lie@exemple.test", null);                       // FICHE_DEJA_LIEE
        compteARelier("rk-6", "contra@exemple.test", "771000007");             // CRITERES_CONTRADICTOIRES
        compteARelier("rk-7", "rien@exemple.test", null);                      // AUCUNE_FICHE
        compteARelier("rk-dg", "dg@exemple.test", null, profil(Profil.DIRECTION).getId(), profil(Profil.ADMIN).getId()); // Directrice : même règle
    }

    @Test
    void criteres_dans_l_ordre_rejets_rapportes_decision_du_fichier_et_rejeu_sans_effet() throws Exception {
        jeu();
        migration.executer(Map.of());

        assertThat(compte("rk-1").getEmployeId()).isEqualTo("f1");
        assertThat(compte("rk-1").isARelier()).isFalse();
        // 1d-2 : les copies du compte sont effacées, l'identité est lue dans la fiche (IdentiteComptes).
        assertThat(compte("rk-1").getNom()).as("copie du nom effacée").isNull();
        assertThat(compte("rk-1").getPoste()).isNull();
        assertThat(identiteComptes.de(compte("rk-1")).nom()).as("identité relue dans la fiche").isEqualTo("Nom-f1");
        assertThat(identiteComptes.de(compte("rk-1")).poste()).isEqualTo("Poste-f1");
        assertThat(compte("rk-2").getEmployeId()).isEqualTo("f9");
        assertThat(compte("rk-4").getEmployeId()).isEqualTo("f4");
        for (String id : List.of("rk-3", "rk-5", "rk-6", "rk-7", "rk-dg")) {
            assertThat(compte(id).getEmployeId()).as(id).isNull();
            assertThat(compte(id).isARelier()).as(id).isTrue();
        }

        Document rapport = dernierRapport();
        Map<String, Integer> parMotif = new TreeMap<>();
        rapport.get("parMotif", Document.class).forEach((k, v) -> parMotif.put(k, (Integer) v));
        assertThat(parMotif).containsExactlyInAnyOrderEntriesOf(Map.of(
                "FICHES_MULTIPLES", 1, "FICHE_DEJA_LIEE", 1, "CRITERES_CONTRADICTOIRES", 1, "AUCUNE_FICHE", 2));
        Document comptages = rapport.get("comptages", Document.class);
        assertThat(comptages.getInteger("lies")).isEqualTo(3);
        assertThat(comptages.getInteger("lieParCritereMatricule")).isEqualTo(1);
        assertThat(comptages.getInteger("lieParCritereEmail")).isEqualTo(1);
        assertThat(comptages.getInteger("lieParCritereTelephone")).isEqualTo(1);
        assertThat(rapport.toJson()).as("aucune valeur personnelle").doesNotContain("@exemple.test", "771000007", "R1");
        assertThat(cas("rk-6").getCandidatsIds()).containsExactlyInAnyOrder("f6", "f7");
        assertThat(cas("rk-3").getCandidatsIds()).containsExactlyInAnyOrder("f2", "f3");
        assertThat(mongoTemplate.find(new Query(Criteria.where("statut").is(StatutRapprochement.A_TRAITER)), Rapprochement.class))
                .hasSize(5).allMatch(r -> r.getNature() == NatureRapprochement.COMPTE);

        Files.createDirectories(Path.of("build/rapports-1d"));
        StringBuilder sortie = new StringBuilder("Migration 0034 sur le jeu de RapprochementComptesIT\n1re passe, comptages : ")
                .append(comptages.toJson()).append("\nparMotif : ").append(parMotif).append('\n');

        // Décision du fichier : rk-7 lié à f8
        migration.executer(Map.of("rk-7", new DecisionsMigration.Decision("rk-7", DecisionsMigration.Action.LIER, "f8", "dsi", LocalDate.of(2026, 12, 10))));
        assertThat(compte("rk-7").getEmployeId()).isEqualTo("f8");
        assertThat(cas("rk-7").getStatut()).isEqualTo(StatutRapprochement.TRAITE);
        sortie.append("2e passe (décision du fichier), comptages : ").append(dernierRapport().get("comptages", Document.class).toJson()).append('\n');
        Files.writeString(Path.of("build/rapports-1d/migration-0034.txt"), sortie.toString());

        // Rejeu : aucun compte ne change, aucun cas nouveau
        List<Compte> avant = mongoTemplate.find(new Query(Criteria.where("_id").regex("^rk-")).with(Sort.by("id")), Compte.class);
        long nbCas = mongoTemplate.count(new Query(), Rapprochement.class);
        migration.executer(Map.of());
        assertThat(mongoTemplate.find(new Query(Criteria.where("_id").regex("^rk-")).with(Sort.by("id")), Compte.class))
                .usingRecursiveComparison().ignoringFields("version").isEqualTo(avant);
        assertThat(mongoTemplate.count(new Query(), Rapprochement.class)).isEqualTo(nbCas);
    }

    @Test
    void decisions_a_l_ecran_et_garde_fous() throws Exception {
        jeu();
        migration.executer(Map.of());
        String validateur = jetonCompte("validateur.rapprochement@exemple.test", VALIDATEUR, Set.of());

        mockMvc.perform(avec(get(BASE), validateur)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        String casRk3 = cas("rk-3").getId();
        mockMvc.perform(avec(get(BASE + "/{id}", casRk3), validateur)).andExpect(status().isOk())
                .andExpect(jsonPath("$.motif").value("FICHES_MULTIPLES"))
                .andExpect(jsonPath("$.candidats.length()").value(2));

        // LIER rk-3 à f2 : lié, tracé, cas clos
        decider(validateur, casRk3, "{\"action\":\"LIER\",\"employeId\":\"f2\",\"motif\":\"Vérifié avec la RH : même personne\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TRAITE"))
                .andExpect(jsonPath("$.decision.action").value("LIER"));
        assertThat(compte("rk-3").getEmployeId()).isEqualTo("f2");
        assertThat(compte("rk-3").getNom()).as("copie du nom effacée (1d-2)").isNull();
        assertThat(identiteComptes.de(compte("rk-3")).nom()).isEqualTo("Nom-f2");
        assertThat(mongoTemplate.exists(new Query(Criteria.where("type").is(TypeEvenementAcces.RAPPROCHEMENT_COMPTE)
                .and("compteId").is("rk-3")), EntreeAcces.class)).isTrue();
        assertThat(mongoTemplate.exists(new Query(Criteria.where("objetId").is("rk-3").and("objetType").is("Compte")), EntreeAudit.class)).isTrue();

        // Rejouer la décision : 409 DEJA_TRANCHE
        decider(validateur, casRk3, "{\"action\":\"LIER\",\"employeId\":\"f3\",\"motif\":\"Second essai sur le même cas\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("DEJA_TRANCHE"));
        // Fiche déjà liée : 409 COMPTE_EXISTANT
        decider(validateur, cas("rk-5").getId(), "{\"action\":\"LIER\",\"employeId\":\"f5\",\"motif\":\"Essai sur une fiche déjà liée\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("COMPTE_EXISTANT"));
        // Fiche inconnue : 404 ; motif trop court : 400 ; EXTERNE sans date : 400
        decider(validateur, cas("rk-5").getId(), "{\"action\":\"LIER\",\"employeId\":\"absente\",\"motif\":\"Fiche qui n'existe pas\"}")
                .andExpect(status().isNotFound());
        decider(validateur, cas("rk-5").getId(), "{\"action\":\"TECHNIQUE\",\"motif\":\"court\"}")
                .andExpect(status().isBadRequest());
        decider(validateur, cas("rk-7").getId(), "{\"action\":\"EXTERNE\",\"motif\":\"Prestataire sans fiche\"}")
                .andExpect(status().isBadRequest());
        // EXTERNE avec date : compte externe
        decider(validateur, cas("rk-7").getId(), "{\"action\":\"EXTERNE\",\"dateExpiration\":\""
                + LocalDate.now().plusMonths(3) + "\",\"motif\":\"Prestataire sans fiche du Personnel\"}")
                .andExpect(status().isOk());
        assertThat(compte("rk-7").getType()).isEqualTo(TypeCompte.EXTERNE);
        assertThat(compte("rk-7").isARelier()).isFalse();
        // Compte de la Directrice (DIRECTION + ADMIN) : toute décision est réservée à DIRECTION (403), LIER compris
        decider(validateur, cas("rk-dg").getId(), "{\"action\":\"TECHNIQUE\",\"motif\":\"Essai hors du profil Direction\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("RESERVE_DIRECTION"));
        decider(validateur, cas("rk-dg").getId(), "{\"action\":\"LIER\",\"employeId\":\"f8\",\"motif\":\"Fiche de la Directrice retrouvée\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("RESERVE_DIRECTION"));
        assertThat(compte("rk-dg").getEmployeId()).isNull();
        decider(jetonDirectrice(), cas("rk-dg").getId(), "{\"action\":\"LIER\",\"employeId\":\"f8\",\"motif\":\"Fiche de la Directrice retrouvée\"}")
                .andExpect(status().isOk());
        assertThat(compte("rk-dg").getEmployeId()).isEqualTo("f8");
    }

    @Test
    void pas_de_decision_sur_son_propre_compte() throws Exception {
        Compte moi = compteARelier("rk-moi", "moi.rapprochement@exemple.test", null, profilDeTest(VALIDATEUR, Set.of()).getId());
        migration.executer(Map.of());
        serviceDroits.invaliderTout();
        decider(jeton(moi), cas("rk-moi").getId(), "{\"action\":\"TECHNIQUE\",\"motif\":\"Je me range moi-même\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("AUTO_MODIFICATION"));
    }

    private org.springframework.test.web.servlet.ResultActions decider(String jeton, String id, String corps) throws Exception {
        return mockMvc.perform(avec(post(BASE + "/{id}/decider", id), jeton)
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private Compte compte(String id) {
        return mongoTemplate.findById(id, Compte.class);
    }

    private Rapprochement cas(String compteId) {
        return mongoTemplate.findOne(new Query(Criteria.where("nature").is(NatureRapprochement.COMPTE)
                .and("objetId").is(compteId)), Rapprochement.class);
    }

    private Document dernierRapport() {
        return mongoTemplate.findOne(new Query(Criteria.where("migrationId").is(ComptesRapprochementMigration.ID))
                .with(Sort.by(Sort.Direction.DESC, "le")), Document.class, RapportMigration.COLLECTION);
    }
}
