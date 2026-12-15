package com.example.Pointage_Cleanic.repositories.productionchimie;

import com.example.Pointage_Cleanic.entities.productionchimie.MatierePremiere;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MatierePremiereRepository extends MongoRepository<MatierePremiere, String> {

    // Code et nom sont lus dans l'article (lot 1 / 1e) : plus de recherche par code ici.
    List<MatierePremiere> findByActifTrue();
}