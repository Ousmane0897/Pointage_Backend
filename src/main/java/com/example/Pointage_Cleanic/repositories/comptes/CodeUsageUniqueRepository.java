package com.example.Pointage_Cleanic.repositories.comptes;

import com.example.Pointage_Cleanic.entities.comptes.CodeUsageUnique;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Codes à usage unique (modèle posé en 1g ; utilisé en 1k et 1m). */
public interface CodeUsageUniqueRepository extends MongoRepository<CodeUsageUnique, String> {
}
