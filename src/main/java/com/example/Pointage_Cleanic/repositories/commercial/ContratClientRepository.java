package com.example.Pointage_Cleanic.repositories.commercial;

import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ContratClientRepository extends MongoRepository<ContratClient, String> {
}
