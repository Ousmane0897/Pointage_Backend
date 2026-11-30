package com.example.Pointage_Cleanic.repositories.parametres;

import com.example.Pointage_Cleanic.entities.parametres.ElementListe;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ElementListeRepository extends MongoRepository<ElementListe, String> {

    List<ElementListe> findByListeOrderByOrdreAscLibelleAsc(String liste);

    Optional<ElementListe> findByListeAndCode(String liste, String code);
}
