package com.example.Pointage_Cleanic.repositories.commercial;

import com.example.Pointage_Cleanic.entities.commercial.Client;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ClientRepository extends MongoRepository<Client, String> {

    List<Client> findByNinea(String ninea);

    List<Client> findByRaisonSocialeNormalisee(String raisonSocialeNormalisee);
}
