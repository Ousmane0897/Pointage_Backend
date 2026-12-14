package com.example.Pointage_Cleanic.Mapper.rh;
import com.example.Pointage_Cleanic.Mapper.DateMapper;

import com.example.Pointage_Cleanic.Dto.rh.EvaluationPeriodiqueDto;
import com.example.Pointage_Cleanic.entities.rh.EvaluationPeriodique;
import org.mapstruct.*;

@Mapper(componentModel = "spring", uses = DateMapper.class)
public interface EvaluationPeriodiqueMapper {

    /** Identité, évaluateur et validateur jamais pris de la requête (1d-2, catégorie B). */
    @Mapping(target = "matricule", ignore = true)
    @Mapping(target = "nom", ignore = true)
    @Mapping(target = "prenom", ignore = true)
    @Mapping(target = "departement", ignore = true)
    @Mapping(target = "poste", ignore = true)
    @Mapping(target = "evaluateurId", ignore = true)
    @Mapping(target = "evaluateurNom", ignore = true)
    @Mapping(target = "validateurCompteId", ignore = true)
    @Mapping(target = "validateurNom", ignore = true)
    EvaluationPeriodique toEntity(EvaluationPeriodiqueDto dto);

    EvaluationPeriodiqueDto toDto(EvaluationPeriodique entity);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employeId", ignore = true)
    @Mapping(target = "grilleId", ignore = true)
    @Mapping(target = "periode", ignore = true)
    @Mapping(target = "statut", ignore = true)
    @Mapping(target = "dateCreation", ignore = true)
    @Mapping(target = "dateAutoEvaluation", ignore = true)
    @Mapping(target = "dateEvaluationManager", ignore = true)
    @Mapping(target = "dateValidation", ignore = true)
    @Mapping(target = "noteGlobale", ignore = true)
    @Mapping(target = "noteAlphabetique", ignore = true)
    @Mapping(target = "matricule", ignore = true)
    @Mapping(target = "nom", ignore = true)
    @Mapping(target = "prenom", ignore = true)
    @Mapping(target = "departement", ignore = true)
    @Mapping(target = "poste", ignore = true)
    @Mapping(target = "evaluateurId", ignore = true)
    @Mapping(target = "evaluateurNom", ignore = true)
    @Mapping(target = "validateurCompteId", ignore = true)
    @Mapping(target = "validateurNom", ignore = true)
    void updateEntityFromDto(EvaluationPeriodiqueDto dto, @MappingTarget EvaluationPeriodique entity);
}