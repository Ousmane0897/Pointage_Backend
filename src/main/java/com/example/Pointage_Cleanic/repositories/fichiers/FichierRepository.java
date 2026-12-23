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
}
