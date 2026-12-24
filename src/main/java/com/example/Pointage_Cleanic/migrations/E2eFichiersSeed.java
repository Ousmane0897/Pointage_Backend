package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.Enum.rh.CategorieDocument;
import com.example.Pointage_Cleanic.Enum.rh.StatutDocument;
import com.example.Pointage_Cleanic.Enum.rh.StatutSanction;
import com.example.Pointage_Cleanic.Enum.rh.TypeSanction;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.rh.DocumentEmploye;
import com.example.Pointage_Cleanic.entities.rh.PieceJointeSanction;
import com.example.Pointage_Cleanic.entities.rh.Sanction;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Essais de bout en bout de 1i (ChangeUnit {@code 9107}, profil {@code e2e}, base dont le nom contient
 * « e2e ») : de quoi exercer les pièces jointes, les façades et l'écran « Fichiers à vérifier ».
 *
 * <ul>
 *   <li>article {@value E2eArticlesSeed#CODE_MATERIEL} : photo (PNG) et fiche technique (PDF), comme
 *       avant 1i, reprises par la 0055 ;</li>
 *   <li>article {@value E2eArticlesSeed#CODE_MP} : fiche technique annoncée PDF dont le contenu est une
 *       image PNG : la 0055 ouvre un cas {@code TYPE_NON_ADMIS} (Stock, VALIDATION {@code stock.catalogue}) ;</li>
 *   <li>fiche {@code E2E-A02} (Aminata Fall) : un document RH en PDF, un second annoncé PDF dont le
 *       contenu est une image PNG (cas {@code TYPE_DIVERGENT}, RH), une pièce libre {@code AUTRE}
 *       déposée après 1i, et une sanction avec une pièce jointe en PDF (CDC §5.10).</li>
 * </ul>
 * Les fichiers d'avant 1i sont posés en octets dans leurs documents, puis la migration 0055 est
 * rejouée, comme au basculement (elle ouvre elle-même les cas). Comptes : ceux des jeux existants
 * ({@code rh@}, {@code stock@}, {@code limite@}, la Directrice).
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eFichiersSeed {

    public static final String DOCUMENT_RH = "e2e-document-cni";
    public static final String DOCUMENT_RH_A_VERIFIER = "e2e-document-attestation";
    public static final String SANCTION = "e2e-sanction-avertissement";
    public static final String PIECE_LIBRE = "e2e-fichier-piece-libre";

    private final MongoTemplate mongoTemplate;
    private final StockageFichiers stockage;
    private final FichiersGridFsMigration fichiers;
    private final Clock clock;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        LocalDateTime maintenant = LocalDateTime.now(clock);

        article(E2eArticlesSeed.ARTICLE_MATERIEL, new Update()
                .set("photo", png("autolaveuse")).set("photoNom", "autolaveuse.png").set("photoMimeType", "image/png")
                .set("ficheTechnique", pdf("Fiche technique autolaveuse")).set("ficheTechniqueNom", "fiche-autolaveuse.pdf")
                .set("ficheTechniqueMimeType", "application/pdf"));
        article(E2eArticlesSeed.ARTICLE_MP, new Update()
                .set("ficheTechnique", png("tensioactif")).set("ficheTechniqueNom", "fiche-tensioactif.pdf")
                .set("ficheTechniqueMimeType", "application/pdf"));

        String agent = E2eReferentielsSeed.DOSSIER_AGENT_2;
        mongoTemplate.insert(document(DOCUMENT_RH, agent, "Carte d'identité", CategorieDocument.CNI, "cni-aminata-fall.pdf",
                pdf("Carte d'identité essai"), "application/pdf", maintenant));
        mongoTemplate.insert(document(DOCUMENT_RH_A_VERIFIER, agent, "Attestation de travail", CategorieDocument.ATTESTATION,
                "attestation.pdf", png("attestation"), "application/pdf", maintenant));

        byte[] constat = pdf("Constat de retard répété");
        PieceJointeSanction piece = new PieceJointeSanction();
        piece.setId("e2e-piece-sanction-1");
        piece.setNom("constat.pdf");
        piece.setMimeType("application/pdf");
        piece.setTaille((long) constat.length);
        piece.setDateUpload(maintenant.toLocalDate());
        piece.setContenu(constat);
        mongoTemplate.insert(Sanction.builder().id(SANCTION).employeId(agent).matricule("E2E-A02").nom("Fall").prenom("Aminata")
                .departement("Exploitation").type(TypeSanction.AVERTISSEMENT).motif("Retards répétés")
                .description("Trois retards sans justificatif sur le mois (jeu d'essai).")
                .dateFaits(maintenant.toLocalDate().minusDays(10)).dateSanction(maintenant.toLocalDate().minusDays(2))
                .piecesJointes(new ArrayList<>(List.of(piece))).statut(StatutSanction.NOTIFICATION)
                .creeParNom("Jeu d'essai").dateCreation(maintenant.toLocalDate()).build());

        fichiers.executer(Map.of());

        // Pièce libre déposée après 1i : GridFS et métadonnée seulement, sans octets dans la fiche
        byte[] contenu = pdf("Certificat de formation essai");
        StockageFichiers.ResultatDepot depot = stockage.deposer(new ByteArrayInputStream(contenu), 0);
        mongoTemplate.insert(Fichier.builder().id(PIECE_LIBRE).stockageRef(depot.stockageRef())
                .nomOriginal("certificat-formation.pdf").mimeType(depot.mimeType()).mimeTypeDeclare("application/pdf")
                .taille(depot.taille()).sha256(depot.sha256())
                .proprietaire(new Fichier.Proprietaire(TypeProprietaireFichier.DOSSIER_EMPLOYE, agent))
                .emplacement("pieces").categorie(CategorieFichier.AUTRE).statut(StatutFichier.ACTIF).origine("SAISIE")
                .creeLe(clock.instant()).build());
        log.info("Profil e2e : jeu de départ 1i créé (fichiers repris par la 0055, deux cas à vérifier, une pièce libre).");
    }

    private void article(String id, Update update) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(id)), update, "articles");
    }

    private static DocumentEmploye document(String id, String employeId, String nom, CategorieDocument categorie,
                                            String fichierNom, byte[] contenu, String type, LocalDateTime maintenant) {
        return DocumentEmploye.builder().id(id).employeId(employeId).employeNom("Fall").employePrenom("Aminata").nom(nom)
                .categorie(categorie).fichierNom(fichierNom).tailleFichier((long) contenu.length).typeMime(type)
                .dateUpload(maintenant).statut(StatutDocument.EN_ATTENTE).fichier(contenu).build();
    }

    /** PDF minimal lisible par un navigateur (aperçu et téléchargement des parcours). */
    static byte[] pdf(String texte) {
        String flux = "BT /F1 18 Tf 72 720 Td (" + texte.replaceAll("[()\\\\]", "") + ") Tj ET";
        List<String> objets = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R "
                        + "/Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length " + flux.getBytes(StandardCharsets.ISO_8859_1).length + " >>\nstream\n" + flux + "\nendstream",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
        StringBuilder b = new StringBuilder("%PDF-1.4\n");
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < objets.size(); i++) {
            positions.add(b.toString().getBytes(StandardCharsets.ISO_8859_1).length);
            b.append(i + 1).append(" 0 obj\n").append(objets.get(i)).append("\nendobj\n");
        }
        int xref = b.toString().getBytes(StandardCharsets.ISO_8859_1).length;
        b.append("xref\n0 ").append(objets.size() + 1).append("\n0000000000 65535 f \n");
        positions.forEach(p -> b.append(String.format("%010d 00000 n \n", p)));
        b.append("trailer\n<< /Size ").append(objets.size() + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref)
                .append("\n%%EOF\n");
        return b.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    /** Image PNG 1 × 1 valide ; {@code marque} rend le contenu propre à chaque fichier (morceau tEXt). */
    static byte[] png(String marque) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        morceau(o, "IHDR", java.nio.ByteBuffer.allocate(13).putInt(1).putInt(1).put((byte) 8).put((byte) 6)
                .put((byte) 0).put((byte) 0).put((byte) 0).array());
        morceau(o, "tEXt", ("Comment\u0000" + marque).getBytes(StandardCharsets.ISO_8859_1));
        java.util.zip.Deflater d = new java.util.zip.Deflater();
        d.setInput(new byte[]{0, 0x1F, 0x6F, (byte) 0xB4, (byte) 0xFF}); // filtre 0, un pixel RGBA
        d.finish();
        byte[] tampon = new byte[64];
        int n = d.deflate(tampon);
        d.end();
        morceau(o, "IDAT", java.util.Arrays.copyOf(tampon, n));
        morceau(o, "IEND", new byte[0]);
        return o.toByteArray();
    }

    private static void morceau(java.io.ByteArrayOutputStream o, String type, byte[] donnees) {
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(t);
        crc.update(donnees);
        o.writeBytes(java.nio.ByteBuffer.allocate(4).putInt(donnees.length).array());
        o.writeBytes(t);
        o.writeBytes(donnees);
        o.writeBytes(java.nio.ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }
}
