package com.example.Pointage_Cleanic.repositories.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.UsageCode;
import com.example.Pointage_Cleanic.entities.comptes.CodeUsageUnique;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

/** Codes à usage unique (modèle posé en 1g ; utilisé en 1k et 1m). Jamais de suppression : invalidation. */
public interface CodeUsageUniqueRepository extends MongoRepository<CodeUsageUnique, String> {

    Optional<CodeUsageUnique> findByDefiHash(String defiHash);

    List<CodeUsageUnique> findByCompteIdAndUsageAndInvalideFalse(String compteId, UsageCode usage);
}
