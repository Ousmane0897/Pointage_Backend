package com.example.Pointage_Cleanic.repositories.comptes;

import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Échecs de connexion par identifiant saisi (lot 1 / 1g, D6). */
public interface TentativeConnexionRepository extends MongoRepository<TentativeConnexion, String> {
}
