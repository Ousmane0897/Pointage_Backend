package com.example.Pointage_Cleanic.controllers.fichiers;

import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.migrations.FichiersGridFsMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiers;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Routes de flux des fichiers existants (lot 1 / 1i, D12) : <b>mêmes octets et mêmes en-têtes</b>
 * avant et après la reprise des octets dans GridFS, pour chacune des 11 routes (13 emplacements :
 * la signature est servie dans la fiche d'intervention, les pièces des sanctions n'ont pas de route).
 * La reprise est faite par la vraie migration 0055 : contenu dans GridFS, métadonnée {@code fichiers},
 * {@code fichierId} posé à côté des octets, qui restent. Une écriture nouvelle ne va plus que dans
 * GridFS ; un fichier retiré n'est plus servi.
 */
class FacadesFichiersOctetParOctetIT extends SecuriteITBase {

    @Autowired private StockageFichiers stockage;
    @Autowired private FichiersGridFsMigration migration;

    private final List<String[]> crees = new ArrayList<>();

    /** Emplacement d'avant 1i : collection, document, chemin des octets et de {@code fichierId}. */
    private record Emplacement(String route, String collection, String id, String cheminFichierId,
                               TypeProprietaireFichier type, CategorieFichier categorie, byte[] octets) {
    }

    @AfterEach
    void menage() {
        for (String[] c : crees) {
            mongoTemplate.getCollection(c[0]).deleteOne(new Document("_id", new ObjectId(c[1])));
            mongoTemplate.remove(new Query(Criteria.where("proprietaire.id").is(c[1])), Fichier.class);
        }
        crees.clear();
    }

    private String inserer(String collection, Document doc) {
        ObjectId id = new ObjectId();
        mongoTemplate.getCollection(collection).insertOne(doc.append("_id", id));
        crees.add(new String[]{collection, id.toHexString()});
        return id.toHexString();
    }

    private List<Emplacement> emplacements() {
        byte[] png = png(3000);
        byte[] pdf = pdf(5000);
        String nomAccentue = "Fiche sécurité \"v2\".pdf";
        List<Emplacement> l = new ArrayList<>();

        String article = inserer("articles", new Document("code", "OCT-ART").append("nom", "Article octets").append("version", 0L)
                .append("actif", true)
                .append("photo", new Binary(png)).append("photoNom", "photo.png").append("photoMimeType", "image/png")
                .append("ficheTechnique", new Binary(pdf)).append("ficheTechniqueNom", "fiche.pdf")
                .append("ficheTechniqueMimeType", "application/pdf"));
        l.add(new Emplacement("/api/stock/produits/" + article + "/photo", "articles", article, "photoFichierId",
                TypeProprietaireFichier.ARTICLE, CategorieFichier.PHOTO, png));
        l.add(new Emplacement("/api/stock/produits/" + article + "/fiche-technique", "articles", article,
                "ficheTechniqueFichierId", TypeProprietaireFichier.ARTICLE, CategorieFichier.FICHE_TECHNIQUE, pdf));

        String dossier = inserer("dossiers_employes", new Document("matricule", "OCT-01").append("nom", "Octet").append("version", 0L)
                .append("prenom", "Test").append("photo", new Binary(png)));
        l.add(new Emplacement("/api/gestion-personnel/employes/" + dossier + "/photo", "dossiers_employes", dossier,
                "photoFichierId", TypeProprietaireFichier.DOSSIER_EMPLOYE, CategorieFichier.PHOTO, png));

        String contrat = inserer("contrats", new Document("employeId", dossier).append("fichierContrat", new Binary(pdf))
                .append("fichierContratNom", "contrat.pdf").append("fichierContratMimeType", "application/pdf"));
        l.add(new Emplacement("/api/gestion-personnel/contrats/" + contrat + "/fichier", "contrats", contrat,
                "fichierContratFichierId", TypeProprietaireFichier.CONTRAT_RH, CategorieFichier.CONTRAT, pdf));

        String document = inserer("documents_employes", new Document("employeId", dossier).append("nom", "CNI")
                .append("fichier", new Binary(pdf)).append("fichierNom", "cni.pdf").append("typeMime", "application/pdf"));
        l.add(new Emplacement("/api/gestion-personnel/documents/" + document + "/telecharger", "documents_employes",
                document, "fichierId", TypeProprietaireFichier.DOCUMENT_EMPLOYE, CategorieFichier.DOCUMENT_RH, pdf));

        String absence = inserer("rh_absences", new Document("employeId", dossier).append("pieceJustificative",
                new Document("id", "pj-1").append("nom", "certificat.pdf").append("mimeType", "application/pdf")
                        .append("taille", (long) pdf.length).append("data", new Binary(pdf))));
        l.add(new Emplacement("/api/temps-presences/absences/" + absence + "/justificatif", "rh_absences", absence,
                "pieceJustificative.fichierId", TypeProprietaireFichier.ABSENCE, CategorieFichier.JUSTIFICATIF, pdf));

        String mp = inserer("production_chimie_matieres_premieres", new Document("code", "OCT-MP").append("nom", "MP").append("version", 0L)
                .append("actif", true).append("ficheSecurite", new Binary(pdf)).append("ficheSecuriteNom", nomAccentue)
                .append("ficheSecuriteMimeType", "application/pdf"));
        l.add(new Emplacement("/api/production-chimie/stock-chimie/matieres-premieres/" + mp + "/fiche-securite",
                "production_chimie_matieres_premieres", mp, "ficheSecuriteFichierId",
                TypeProprietaireFichier.MATIERE_PREMIERE, CategorieFichier.FDS, pdf));

        String ctrlChimie = inserer("production_chimie_controles_qualite", new Document("lotId", "lot-octets")
                .append("photos", List.of(new Document("nomFichier", "cq.png").append("mimeType", "image/png")
                        .append("taille", (long) png.length).append("contenu", new Binary(png)))));
        l.add(new Emplacement("/api/production-chimie/controle-qualite/controles/" + ctrlChimie + "/photos/0",
                "production_chimie_controles_qualite", ctrlChimie, "photos.0.fichierId",
                TypeProprietaireFichier.CONTROLE_CHIMIE, CategorieFichier.PHOTO, png));

        String ctrlTerrain = inserer("terrain_controles", new Document("siteId", "site-octets")
                .append("photos", List.of(new Document("nomFichier", "ct.png").append("mimeType", "image/png")
                        .append("contenu", new Binary(png)))));
        l.add(new Emplacement("/api/terrain/controles-terrain/" + ctrlTerrain + "/photos/0", "terrain_controles",
                ctrlTerrain, "photos.0.fichierId", TypeProprietaireFichier.CONTROLE_TERRAIN, CategorieFichier.PHOTO, png));

        String intervention = inserer("terrain_interventions", new Document("siteId", "site-octets")
                .append("photos", List.of(new Document("nomFichier", "int.png").append("mimeType", "image/png")
                        .append("tailleOctets", (long) png.length).append("contenu", new Binary(png)))));
        l.add(new Emplacement("/api/terrain/interventions/" + intervention + "/photos/0", "terrain_interventions",
                intervention, "photos.0.fichierId", TypeProprietaireFichier.INTERVENTION, CategorieFichier.PHOTO, png));

        String site = inserer("sites_clients", new Document("code", "OCT-SITE").append("nom", "Site octets").append("version", 0L)
                .append("actif", true).append("cahierDesChargesFichier", new Binary(pdf))
                .append("cahierDesChargesNomFichier", "cahier.pdf").append("cahierDesChargesMimeType", "application/pdf"));
        l.add(new Emplacement("/api/terrain/sites-clients/" + site + "/cahier-charges", "sites_clients", site,
                "cahierDesChargesFichierId", TypeProprietaireFichier.SITE_CLIENT, CategorieFichier.CAHIER_DES_CHARGES, pdf));
        return l;
    }

    /** Reprise par la vraie migration 0055 ; renvoie le {@code fichierId} posé sur l'élément. */
    private String reprendre(Emplacement e) {
        migration.executer(Map.of());
        Object v = mongoTemplate.getCollection(e.collection()).find(new Document("_id", new ObjectId(e.id()))).first();
        for (String partie : e.cheminFichierId().split("\\.")) {
            v = v instanceof Document d ? d.get(partie) : v instanceof List<?> l ? l.get(Integer.parseInt(partie)) : null;
        }
        assertThat(v).as(e.route() + " : fichierId posé par la 0055").isInstanceOf(String.class);
        return (String) v;
    }

    private Map<String, Object> lire(String route, String jeton) throws Exception {
        MockHttpServletResponse r = mockMvc.perform(avec(get(route), jeton)).andReturn().getResponse();
        assertThat(r.getStatus()).as(route + " : " + r.getContentAsString()).isEqualTo(200);
        return Map.of("octets", r.getContentAsByteArray(),
                "type", String.valueOf(r.getContentType()),
                "disposition", String.valueOf(r.getHeader("Content-Disposition")),
                "taille", String.valueOf(r.getHeader("Content-Length")));
    }

    @Test
    void chaque_route_sert_les_memes_octets_et_en_tetes_avant_et_apres_la_reprise() throws Exception {
        String jeton = jetonDirectrice();
        List<Emplacement> jeu = emplacements();
        List<Map<String, Object>> avants = new ArrayList<>();
        for (Emplacement e : jeu) {
            Map<String, Object> avant = lire(e.route(), jeton);
            assertThat((byte[]) avant.get("octets")).as(e.route() + " avant").isEqualTo(e.octets());
            avants.add(avant);
        }
        migration.executer(Map.of());
        for (int i = 0; i < jeu.size(); i++) {
            Emplacement e = jeu.get(i);
            Map<String, Object> avant = avants.get(i);
            String fichierId = reprendre(e);
            assertThat(mongoTemplate.findById(fichierId, Fichier.class).getOrigine()).isEqualTo(FichiersGridFsMigration.ID);
            Map<String, Object> apres = lire(e.route(), jeton);
            assertThat((byte[]) apres.get("octets")).as(e.route() + " après").isEqualTo(e.octets());
            assertThat(apres.get("type")).as(e.route() + " type").isEqualTo(avant.get("type"));
            assertThat(apres.get("disposition")).as(e.route() + " disposition").isEqualTo(avant.get("disposition"));
            assertThat(apres.get("taille")).as(e.route() + " taille").isEqualTo(String.valueOf(e.octets().length));
        }
    }

    @Test
    void un_depot_corrompu_au_3e_element_n_arrete_pas_la_migration_et_l_element_reste_servi() throws Exception {
        migration.executer(Map.of()); // restes d'autres classes de test : cette exécution ne voit que le jeu
        String jeton = jetonDirectrice();
        List<Emplacement> jeu = emplacements();
        long depotsAvant = mongoTemplate.getCollection("fs.files").countDocuments();
        migration.observer(new FichiersGridFsMigration.Observateur() {
            @Override
            public StockageFichiers.ResultatDepot depot(int element, int essai, StockageFichiers.ResultatDepot d) {
                // 3e élément : dépôt corrompu aux deux essais.
                return element == 3 ? new StockageFichiers.ResultatDepot(d.stockageRef(), d.mimeType(), d.taille(),
                        "0".repeat(64)) : d;
            }
        });
        try {
            migration.executer(Map.of());
        } finally {
            migration.observer(null);
        }

        List<Emplacement> nonCopies = jeu.stream().filter(e -> fichierIdDe(e) == null).toList();
        assertThat(nonCopies).as("seul le 3e élément reste sans fichierId").hasSize(1);
        Emplacement fautif = nonCopies.get(0);
        assertThat(fautif.type()).as("3e emplacement de la migration").isEqualTo(TypeProprietaireFichier.DOCUMENT_EMPLOYE);
        assertThat((byte[]) lire(fautif.route(), jeton).get("octets")).as("octets toujours servis").isEqualTo(fautif.octets());
        for (Emplacement e : jeu) {
            if (e != fautif) {
                assertThat((byte[]) lire(e.route(), jeton).get("octets")).as(e.route()).isEqualTo(e.octets());
            }
        }
        assertThat(mongoTemplate.getCollection("fs.files").countDocuments() - depotsAvant)
                .as("les deux dépôts fautifs retirés, les autres gardés").isEqualTo(jeu.size() - 1);
        String cle = FichiersGridFsMigration.cleEchec(TypeProprietaireFichier.DOCUMENT_EMPLOYE, fautif.id(), "fichier");
        Document cas = mongoTemplate.getCollection("rapprochements").find(new Document("objetId", cle)).first();
        assertThat(cas.getString("motif")).isEqualTo(FichiersGridFsMigration.ECHEC_COPIE);
        assertThat(cas.getString("statut")).isEqualTo("A_TRAITER");
        Document rapport = mongoTemplate.getCollection("migration_rapports")
                .find(new Document("migrationId", FichiersGridFsMigration.ID)).sort(new Document("le", -1)).first();
        assertThat(rapport.get("comptages", Document.class).getInteger("echecsCopie")).isEqualTo(1);
        assertThat(mongoTemplate.getCollection("journal_audit").countDocuments(new Document("objetType", "depotFichierDivergent")
                .append("action", "PURGE").append("le", new Document("$gte", java.util.Date.from(java.time.Instant.now()
                        .minusSeconds(120)))))).isGreaterThanOrEqualTo(2);

        // Nouvelle exécution du bean, comme le ferait une ChangeUnit de rattrapage (pas un redémarrage
        // Mongock : la 0055, terminée, ne repasse pas) : l'élément est copié et son cas se ferme.
        migration.executer(Map.of());
        assertThat(fichierIdDe(fautif)).isNotNull();
        assertThat((byte[]) lire(fautif.route(), jeton).get("octets")).isEqualTo(fautif.octets());
        Document ferme = mongoTemplate.getCollection("rapprochements").find(new Document("objetId", cle)).first();
        assertThat(ferme.getString("statut")).isEqualTo("TRAITE");
        mongoTemplate.getCollection("rapprochements").deleteOne(new Document("objetId", cle));
    }

    private String fichierIdDe(Emplacement e) {
        Object v = mongoTemplate.getCollection(e.collection()).find(new Document("_id", new ObjectId(e.id()))).first();
        for (String partie : e.cheminFichierId().split("\\.")) {
            v = v instanceof Document d ? d.get(partie) : v instanceof List<?> l ? l.get(Integer.parseInt(partie)) : null;
        }
        return v instanceof String s ? s : null;
    }

    @Test
    void le_nom_d_un_fichier_est_echappe_dans_l_en_tete() throws Exception {
        Emplacement fds = emplacements().stream().filter(e -> e.categorie() == CategorieFichier.FDS).findFirst().orElseThrow();
        String disposition = (String) lire(fds.route(), jetonDirectrice()).get("disposition");
        assertThat(disposition).startsWith("inline;").contains("filename*=UTF-8''").doesNotContain("\"v2\"");
    }

    @Test
    void la_photo_d_un_employe_porte_son_vrai_type() throws Exception {
        Emplacement photo = emplacements().stream().filter(e -> e.type() == TypeProprietaireFichier.DOSSIER_EMPLOYE)
                .findFirst().orElseThrow();
        assertThat(lire(photo.route(), jetonDirectrice()).get("type")).isEqualTo("image/png");
    }

    @Test
    void une_ecriture_nouvelle_ne_va_que_dans_gridfs_et_l_ancien_fichier_est_remplace() throws Exception {
        Emplacement fiche = emplacements().stream().filter(e -> e.categorie() == CategorieFichier.FICHE_TECHNIQUE)
                .findFirst().orElseThrow();
        String ancien = reprendre(fiche);
        String stock = jetonCompte("octets.stock@test.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of());
        byte[] nouvelle = pdf(7000);
        nouvelle[100] = 'N';
        mockMvc.perform(avec(multipart("/api/stock/produits/" + fiche.id())
                        .file(new MockMultipartFile("produit", "", MediaType.APPLICATION_JSON_VALUE,
                                "{\"code\":\"OCT-ART\",\"nom\":\"Article octets\",\"famille\":\"CONSOMMABLES\",\"nature\":\"CONSOMMABLE\"}"
                                        .getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("ficheTechnique", "fiche-v2.pdf", "application/pdf", nouvelle))
                        .with(r -> {
                            r.setMethod("PUT");
                            return r;
                        }), stock))
                .andExpect(status().isOk());

        Document art = mongoTemplate.getCollection("articles").find(new Document("_id", new ObjectId(fiche.id()))).first();
        assertThat(art.get("ficheTechnique")).as("plus d'octets dans le document").isNull();
        String nouvelId = art.getString("ficheTechniqueFichierId");
        assertThat(nouvelId).isNotEqualTo(ancien);
        assertThat(mongoTemplate.findById(ancien, Fichier.class).getStatut()).isEqualTo(StatutFichier.REMPLACE);
        assertThat(mongoTemplate.findById(nouvelId, Fichier.class).getRemplace()).isEqualTo(ancien);
        assertThat((byte[]) lire(fiche.route(), stock).get("octets")).isEqualTo(nouvelle);
    }

    /** Copies des octets d'avant 1i d'un propriétaire (même empreinte), vérifiées octet par octet. */
    private List<Fichier> copiesVerifiees(Emplacement e) throws Exception {
        String empreinte = com.example.Pointage_Cleanic.services.fichiers.StockageFichiersGridFs.sha256Hex(e.octets());
        List<Fichier> copies = mongoTemplate.find(new Query(Criteria.where("proprietaire.id").is(e.id())
                .and("sha256").is(empreinte)), Fichier.class);
        for (Fichier c : copies) {
            try (java.io.InputStream in = stockage.lire(c.getStockageRef())) {
                assertThat(in.readAllBytes()).as("copie octet par octet").isEqualTo(e.octets());
            }
        }
        return copies;
    }

    private void remplacerFicheTechnique(Emplacement fiche, byte[] contenu, String jeton) throws Exception {
        mockMvc.perform(avec(multipart("/api/stock/produits/" + fiche.id())
                        .file(new MockMultipartFile("produit", "", MediaType.APPLICATION_JSON_VALUE,
                                "{\"code\":\"OCT-ART\",\"nom\":\"Article octets\",\"famille\":\"CONSOMMABLES\",\"nature\":\"CONSOMMABLE\"}"
                                        .getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("ficheTechnique", "fiche-v2.pdf", "application/pdf", contenu))
                        .with(r -> {
                            r.setMethod("PUT");
                            return r;
                        }), jeton))
                .andExpect(status().isOk());
    }

    @Test
    void remplacer_un_element_non_repris_copie_ses_anciens_octets_une_seule_fois() throws Exception {
        Emplacement fiche = emplacements().stream().filter(e -> e.categorie() == CategorieFichier.FICHE_TECHNIQUE)
                .findFirst().orElseThrow();
        String stock = jetonCompte("octets.stock2@test.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of());
        byte[] nouvelle = pdf(6000);
        nouvelle[100] = 'M';
        remplacerFicheTechnique(fiche, nouvelle, stock); // élément sans fichierId (la 0055 ne l'a pas repris)

        Document art = mongoTemplate.getCollection("articles").find(new Document("_id", new ObjectId(fiche.id()))).first();
        String enPlace = art.getString("ficheTechniqueFichierId");
        List<Fichier> copies = copiesVerifiees(fiche);
        assertThat(copies).as("anciens octets copiés au premier accès").hasSize(1);
        assertThat(copies.get(0).getStatut()).isEqualTo(StatutFichier.REMPLACE);
        assertThat(copies.get(0).getRemplacePar()).isEqualTo(enPlace);
        assertThat(copies.get(0).getOrigine()).isEqualTo("REPRISE_AU_PREMIER_ACCES");
        assertThat(copies.get(0).getNomOriginal()).isEqualTo("fiche.pdf");
        assertThat(art.get("ficheTechnique")).as("gardés par la copie, donc vidés du document").isNull();
        assertThat((byte[]) lire(fiche.route(), stock).get("octets")).isEqualTo(nouvelle);

        byte[] troisieme = pdf(6500);
        troisieme[100] = 'T';
        remplacerFicheTechnique(fiche, troisieme, stock);
        assertThat(copiesVerifiees(fiche)).as("une seule copie").hasSize(1);
        assertThat((byte[]) lire(fiche.route(), stock).get("octets")).isEqualTo(troisieme);
    }

    /** Consigne du 24/12 : la copie au premier accès ferme le cas ECHEC_COPIE de la place. */
    @Test
    void la_copie_au_premier_acces_ferme_le_cas_echec_copie_de_la_place() throws Exception {
        migration.executer(Map.of()); // restes d'autres classes de test
        List<Emplacement> jeu = emplacements();
        migration.observer(new FichiersGridFsMigration.Observateur() {
            @Override
            public StockageFichiers.ResultatDepot depot(int element, int essai, StockageFichiers.ResultatDepot d) {
                return new StockageFichiers.ResultatDepot(d.stockageRef(), d.mimeType(), d.taille(), "0".repeat(64));
            }
        });
        try {
            migration.executer(Map.of()); // toutes les copies du jeu échouent
        } finally {
            migration.observer(null);
        }
        Emplacement fiche = jeu.stream().filter(e -> e.categorie() == CategorieFichier.FICHE_TECHNIQUE).findFirst().orElseThrow();
        Emplacement photo = jeu.stream().filter(e -> e.type() == TypeProprietaireFichier.ARTICLE
                && e.categorie() == CategorieFichier.PHOTO).findFirst().orElseThrow();
        String cleFiche = FichiersGridFsMigration.cleEchec(TypeProprietaireFichier.ARTICLE, fiche.id(), "ficheTechnique");
        String clePhoto = FichiersGridFsMigration.cleEchec(TypeProprietaireFichier.ARTICLE, photo.id(), "photo");
        try {
            Document ouvert = mongoTemplate.getCollection("rapprochements").find(new Document("objetId", cleFiche)).first();
            assertThat(ouvert.getString("motif")).isEqualTo(FichiersGridFsMigration.ECHEC_COPIE);
            assertThat(ouvert.getString("statut")).isEqualTo("A_TRAITER");

            String stock = jetonCompte("octets.stock3@test.sn", Map.of("stock.catalogue", NiveauDroit.SAISIE), Set.of());
            byte[] nouvelle = pdf(6100);
            nouvelle[100] = 'N';
            remplacerFicheTechnique(fiche, nouvelle, stock);

            assertThat(copiesVerifiees(fiche)).as("anciens octets copiés au premier accès").hasSize(1);
            Document ferme = mongoTemplate.getCollection("rapprochements").find(new Document("objetId", cleFiche)).first();
            assertThat(ferme.getString("statut")).isEqualTo("TRAITE");
            Document decision = ferme.get("decision", Document.class);
            assertThat(decision.getString("action")).isEqualTo(FichiersGridFsMigration.COPIE_REUSSIE);
            assertThat(decision.getString("cibleId")).isEqualTo(copiesVerifiees(fiche).get(0).getId());
            assertThat(mongoTemplate.getCollection("journal_audit").countDocuments(new Document("objetType", "Rapprochement")
                    .append("objetId", ouvert.getObjectId("_id").toHexString()).append("action", "MODIFICATION")))
                    .as("fermeture au journal d'audit").isEqualTo(1);
            assertThat(mongoTemplate.getCollection("rapprochements").find(new Document("objetId", clePhoto)).first()
                    .getString("statut")).as("le cas d'une autre place reste ouvert").isEqualTo("A_TRAITER");
        } finally {
            for (Emplacement e : jeu) {
                mongoTemplate.getCollection("rapprochements").deleteMany(new Document("objetId",
                        new Document("$regex", "^[A-Z_]+:" + e.id() + ":")));
            }
        }
    }

    @Test
    void retirer_un_element_non_repris_copie_ses_anciens_octets_et_ne_les_sert_plus() throws Exception {
        Emplacement contrat = emplacements().stream().filter(e -> e.type() == TypeProprietaireFichier.CONTRAT_RH)
                .findFirst().orElseThrow();
        String rh = jetonCompte("octets.rh2@test.sn", Map.of("rh.contrats", NiveauDroit.SAISIE), Set.of());
        mockMvc.perform(avec(post("/api/gestion-personnel/contrats/" + contrat.id() + "/fichier/retirer")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Contrat scanné à l'envers\"}"), rh))
                .andExpect(status().isOk());

        mockMvc.perform(avec(get(contrat.route()), rh)).andExpect(status().isNotFound());
        Document doc = mongoTemplate.getCollection(contrat.collection()).find(new Document("_id", new ObjectId(contrat.id()))).first();
        assertThat(doc.get("fichierContrat")).as("vidés du document").isNull();
        assertThat(doc.get("fichierContratFichierId")).isNull();
        List<Fichier> copies = copiesVerifiees(contrat);
        assertThat(copies).hasSize(1);
        assertThat(copies.get(0).getStatut()).isEqualTo(StatutFichier.RETIRE);
        assertThat(copies.get(0).getMotifRetrait()).isEqualTo("Contrat scanné à l'envers");
        assertThat(copies.get(0).getRetireLe()).isNotNull();
    }

    @Test
    void un_fichier_retire_n_est_plus_servi_et_n_est_pas_supprime() throws Exception {
        Emplacement contrat = emplacements().stream().filter(e -> e.type() == TypeProprietaireFichier.CONTRAT_RH)
                .findFirst().orElseThrow();
        String fichierId = reprendre(contrat);
        String rh = jetonCompte("octets.rh@test.sn", Map.of("rh.contrats", NiveauDroit.SAISIE), Set.of());
        mockMvc.perform(avec(post("/api/gestion-personnel/contrats/" + contrat.id() + "/fichier/retirer")
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"court\"}"), rh)).andExpect(status().isBadRequest());
        mockMvc.perform(avec(post("/api/gestion-personnel/contrats/" + contrat.id() + "/fichier/retirer")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Contrat scanné à l'envers\"}"), rh))
                .andExpect(status().isOk());

        mockMvc.perform(avec(get(contrat.route()), rh)).andExpect(status().isNotFound());
        Fichier f = mongoTemplate.findById(fichierId, Fichier.class);
        assertThat(f.getStatut()).isEqualTo(StatutFichier.RETIRE);
        assertThat(f.getMotifRetrait()).isEqualTo("Contrat scanné à l'envers");
        assertThat(stockage.existe(f.getStockageRef())).as("contenu conservé").isTrue();
    }

    @Test
    void un_fichier_hors_des_types_admis_est_refuse_par_la_route_de_son_proprietaire() throws Exception {
        Emplacement site = emplacements().stream().filter(e -> e.type() == TypeProprietaireFichier.SITE_CLIENT)
                .findFirst().orElseThrow();
        String terrain = jetonCompte("octets.terrain@test.sn", Map.of("terrain.sitesClients", NiveauDroit.SAISIE), Set.of());
        MockHttpServletResponse r = mockMvc.perform(avec(multipart("/api/terrain/sites-clients/" + site.id())
                        .file(new MockMultipartFile("site", "", MediaType.APPLICATION_JSON_VALUE,
                                "{\"code\":\"OCT-SITE\",\"nom\":\"Site octets\"}".getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("cahierDesCharges", "cahier.pdf", "application/pdf", png(500)))
                        .with(q -> {
                            q.setMethod("PUT");
                            return q;
                        }), terrain))
                .andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(415);
        assertThat(r.getContentAsString()).contains("TYPE_NON_ADMIS");
    }

    @Test
    void la_signature_va_dans_gridfs_et_revient_en_data_url_sans_doublon() throws Exception {
        String dossier = inserer("dossiers_employes", new Document("matricule", "OCT-EXP").append("nom", "Agent")
                .append("prenom", "Terrain").append("departement", "Opération").append("version", 0L));
        String site = inserer("sites_clients", new Document("code", "OCT-SITE-2").append("nom", "Site signature")
                .append("actif", true).append("version", 0L));
        String terrain = jetonCompte("octets.interventions@test.sn",
                Map.of("terrain.interventions", NiveauDroit.SAISIE, "terrain.sitesClients", NiveauDroit.LECTURE), Set.of());
        String dataUrl = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(png(800));
        String fiche = "{\"siteId\":\"" + site + "\",\"employeId\":\"" + dossier + "\",\"signatureClient\":"
                + "{\"nom\":\"Client\",\"dataUrl\":\"" + dataUrl + "\"}}";
        MockHttpServletResponse cree = mockMvc.perform(avec(multipart("/api/terrain/interventions")
                .file(new MockMultipartFile("fiche", "", MediaType.APPLICATION_JSON_VALUE, fiche.getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("photos", "a.png", "image/png", png(600)))
                .file(new MockMultipartFile("photos", "b.png", "image/png", png(700))), terrain)).andReturn().getResponse();
        assertThat(cree.getStatus()).as(cree.getContentAsString()).isEqualTo(201);
        com.fasterxml.jackson.databind.JsonNode dto = objectMapper.readTree(cree.getContentAsString());
        String id = dto.get("id").asText();
        crees.add(new String[]{"terrain_interventions", id});
        assertThat(dto.at("/signatureClient/dataUrl").asText()).as("rendue à l'écran").isEqualTo(dataUrl);

        Document enBase = mongoTemplate.getCollection("terrain_interventions").find(new Document("_id", new ObjectId(id))).first();
        Document sig = enBase.get("signatureClient", Document.class);
        assertThat(sig.get("dataUrl")).as("plus de base64 dans la fiche").isNull();
        String signatureId = sig.getString("fichierId");
        assertThat(mongoTemplate.findById(signatureId, Fichier.class).getCategorie()).isEqualTo(CategorieFichier.SIGNATURE);
        List<Document> photos = enBase.getList("photos", Document.class);
        assertThat(photos).hasSize(2).allSatisfy(ph -> assertThat(ph.get("contenu")).isNull());
        String premiere = photos.get(0).getString("fichierId");

        // Même fiche renvoyée telle que lue (data URL reconstruite), sans la première photo.
        String modifiee = "{\"siteId\":\"" + site + "\",\"employeId\":\"" + dossier + "\",\"photosConservees\":[1],"
                + "\"signatureClient\":{\"nom\":\"Client\",\"dataUrl\":\"" + dto.at("/signatureClient/dataUrl").asText() + "\"}}";
        MockHttpServletResponse maj = mockMvc.perform(avec(multipart("/api/terrain/interventions/" + id)
                .file(new MockMultipartFile("fiche", "", MediaType.APPLICATION_JSON_VALUE, modifiee.getBytes(StandardCharsets.UTF_8)))
                .with(r -> {
                    r.setMethod("PUT");
                    return r;
                }), terrain)).andReturn().getResponse();
        assertThat(maj.getStatus()).as(maj.getContentAsString()).isEqualTo(200);
        enBase = mongoTemplate.getCollection("terrain_interventions").find(new Document("_id", new ObjectId(id))).first();
        assertThat(enBase.get("signatureClient", Document.class).getString("fichierId")).as("même signature, même fichier")
                .isEqualTo(signatureId);
        assertThat(mongoTemplate.count(new Query(Criteria.where("proprietaire.id").is(id)
                .and("categorie").is(CategorieFichier.SIGNATURE)), Fichier.class)).isEqualTo(1);
        assertThat(mongoTemplate.findById(premiere, Fichier.class).getStatut()).as("photo non conservée")
                .isEqualTo(StatutFichier.RETIRE);
        assertThat(enBase.getList("photos", Document.class)).hasSize(1);

        mockMvc.perform(avec(get("/api/terrain/interventions/" + id + "/pdf"), terrain)).andExpect(status().isOk());
    }

    static byte[] png(int taille) {
        byte[] b = new byte[taille];
        Arrays.fill(b, (byte) 7);
        byte[] entete = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R'};
        System.arraycopy(entete, 0, b, 0, entete.length);
        return b;
    }

    static byte[] pdf(int taille) {
        byte[] b = new byte[taille];
        Arrays.fill(b, (byte) 'x');
        byte[] entete = "%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(entete, 0, b, 0, entete.length);
        return b;
    }
}
