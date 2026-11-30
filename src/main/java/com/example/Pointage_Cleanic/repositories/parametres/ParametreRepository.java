package com.example.Pointage_Cleanic.repositories.parametres;

import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDate;
import java.util.List;

public interface ParametreRepository extends MongoRepository<Parametre, String> {

    List<Parametre> findByCleOrderByDateEffetAsc(String cle);

    boolean existsByCleAndDateEffetAndAnnuleeFalse(String cle, LocalDate dateEffet);
}
