package com.example.Pointage_Cleanic.repositories.comptes;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Comptes de connexion (lot 1 / 1g, D9). */
public interface CompteRepository extends MongoRepository<Compte, String> {

    Optional<Compte> findByIdentifiantsEmail(String email);
    List<Compte> findByEmployeId(String employeId);

    /** Numéro du second facteur (1k), unique : index {@code telephone_unique}. */
    Optional<Compte> findByIdentifiantsTelephone(String telephone);

    List<Compte> findByProfilIdsContainingAndActifTrue(String profilId);

    List<Compte> findByProfilIdsContaining(String profilId);

    List<Compte> findByActifTrue();

    List<Compte> findByActifTrueAndDesactivationProgrammeeLeLessThanEqual(LocalDate date);
}
