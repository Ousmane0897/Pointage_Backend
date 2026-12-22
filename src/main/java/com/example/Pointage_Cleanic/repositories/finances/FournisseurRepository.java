package com.example.Pointage_Cleanic.repositories.finances;

import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface FournisseurRepository extends MongoRepository<Fournisseur, String> {

    List<Fournisseur> findByNinea(String ninea);

    List<Fournisseur> findByRaisonSocialeNormalisee(String raisonSocialeNormalisee);
}
