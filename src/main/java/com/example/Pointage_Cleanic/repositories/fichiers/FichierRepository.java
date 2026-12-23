package com.example.Pointage_Cleanic.repositories.fichiers;

import com.example.Pointage_Cleanic.Enum.fichiers.StatutFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface FichierRepository extends MongoRepository<Fichier, String> {

    List<Fichier> findByProprietaireTypeAndProprietaireIdAndStatutInOrderByCreeLeDesc(
            TypeProprietaireFichier type, String proprietaireId, Collection<StatutFichier> statuts);

    boolean existsByStockageRef(String stockageRef);

    /** Un fichier du propriétaire garde-t-il déjà ce contenu (reprise au premier accès, 1i) ? */
    boolean existsByProprietaireTypeAndProprietaireIdAndSha256(TypeProprietaireFichier type, String proprietaireId,
                                                               String sha256);
}
