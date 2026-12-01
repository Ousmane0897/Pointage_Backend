package com.example.Pointage_Cleanic.repositories.comptes;

import com.example.Pointage_Cleanic.entities.comptes.Profil;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

/** Profils de droits (lot 1 / 1g, D9). */
public interface ProfilRepository extends MongoRepository<Profil, String> {

    Optional<Profil> findByCode(String code);
}
