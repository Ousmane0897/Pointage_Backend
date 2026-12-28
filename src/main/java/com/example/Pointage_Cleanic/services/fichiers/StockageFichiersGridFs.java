package com.example.Pointage_Cleanic.services.fichiers;

import com.example.Pointage_Cleanic.exception.FichierException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.GridFSBuckets;
import com.mongodb.client.gridfs.GridFSUploadStream;
import com.mongodb.client.gridfs.model.GridFSFile;
import com.mongodb.client.gridfs.model.GridFSUploadOptions;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * {@link StockageFichiers} sur GridFS (lot 1 / 1i, D12), seau par défaut {@code fs} de la base de
 * l'application : les fichiers sont sauvegardés avec elle. Le contenu passe en flux : seul un tampon
 * de lecture est en mémoire, pas le fichier entier. Le nom de dépôt GridFS est neutre ({@code fichier}) :
 * le nom d'origine, éventuellement personnel, reste dans la métadonnée {@code fichiers}.
 */
@Component
public class StockageFichiersGridFs implements StockageFichiers {

    static final String NOM_DEPOT = "fichier";
    private static final int TAMPON = 64 * 1024;

    private final GridFsTemplate gridFs;
    private final MongoDatabaseFactory databaseFactory;

    public StockageFichiersGridFs(GridFsTemplate gridFs, MongoDatabaseFactory databaseFactory) {
        this.gridFs = gridFs;
        this.databaseFactory = databaseFactory;
    }

    @Override
    public ResultatDepot deposer(InputStream contenu, long tailleMax) {
        MessageDigest sha256;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        GridFSUploadStream depot = null;
        try {
            BufferedInputStream tampon = new BufferedInputStream(contenu, TAMPON);
            tampon.mark(1);
            if (tampon.read() < 0) {
                throw FichierException.vide();
            }
            tampon.reset();
            String type = DetectionType.detecter(tampon);
            GridFSBucket seau = GridFSBuckets.create(databaseFactory.getMongoDatabase());
            depot = seau.openUploadStream(NOM_DEPOT, new GridFSUploadOptions()
                    .metadata(new Document("_contentType", type).append("depot", "1i")));
            byte[] morceau = new byte[TAMPON];
            long lus = 0;
            int n;
            while ((n = tampon.read(morceau)) > 0) {
                lus += n;
                if (tailleMax > 0 && lus > tailleMax) {
                    throw FichierException.tropVolumineux(tailleMax);
                }
                sha256.update(morceau, 0, n);
                depot.write(morceau, 0, n);
            }
            depot.close();
            ObjectId id = depot.getObjectId();
            depot = null;
            return new ResultatDepot(id.toHexString(), type, lus, HexFormat.of().formatHex(sha256.digest()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (depot != null) {
                // Dépôt interrompu (trop gros, flux en erreur) : GridFS retire les morceaux déjà écrits.
                depot.abort();
            }
        }
    }

    /** Empreinte sha256 en hexadécimal, comme celle d'un dépôt (comparaison d'un contenu déjà connu). */
    public static String sha256Hex(byte[] octets) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(octets));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public InputStream lire(String stockageRef) {
        GridFSFile fichier = trouver(stockageRef);
        if (fichier == null) {
            throw new ResourceNotFoundException("Contenu du fichier introuvable");
        }
        try {
            return gridFs.getResource(fichier).getInputStream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public boolean existe(String stockageRef) {
        return trouver(stockageRef) != null;
    }

    private GridFSFile trouver(String stockageRef) {
        if (stockageRef == null || !ObjectId.isValid(stockageRef)) {
            return null;
        }
        return gridFs.findOne(new Query(Criteria.where("_id").is(new ObjectId(stockageRef))));
    }
}
