package com.example.Pointage_Cleanic.repositories.comptes;

import com.example.Pointage_Cleanic.entities.comptes.JetonRafraichissement;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

/** Jetons de rafraîchissement (lot 1 / 1g, F018). */
public interface JetonRafraichissementRepository extends MongoRepository<JetonRafraichissement, String> {

    Optional<JetonRafraichissement> findByHash(String hash);

    List<JetonRafraichissement> findByFamille(String famille);

    List<JetonRafraichissement> findByCompteIdAndRevoqueFalse(String compteId);
}
