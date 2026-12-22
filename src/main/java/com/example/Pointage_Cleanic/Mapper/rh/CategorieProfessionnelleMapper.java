package com.example.Pointage_Cleanic.Mapper.rh;

import com.example.Pointage_Cleanic.Dto.rh.CategorieProfessionnelleDto;
import com.example.Pointage_Cleanic.Dto.rh.VersionGrilleDto;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

/**
 * Grille des salaires (lot 1 / 1f) : les champs de la version en vigueur, la liste des versions
 * et la désactivation sont posés par {@code CategorieProfessionnelleService}, jamais copiés du DTO.
 */
@Mapper
public interface CategorieProfessionnelleMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "versions", ignore = true)
    @Mapping(target = "paieOrigine", ignore = true)
    @Mapping(target = "actif", ignore = true)
    @Mapping(target = "motifDesactivation", ignore = true)
    @Mapping(target = "dateCreation", ignore = true)
    @Mapping(target = "dateModification", ignore = true)
    CategorieProfessionnelle toEntity(CategorieProfessionnelleDto dto);

    @Mapping(target = "salaireBase", ignore = true)
    @Mapping(target = "primes", ignore = true)
    @Mapping(target = "indemnites", ignore = true)
    @Mapping(target = "dateEffet", ignore = true)
    @Mapping(target = "dateEffetEnVigueur", ignore = true)
    @Mapping(target = "prochaineDateEffet", ignore = true)
    @Mapping(target = "versions", ignore = true)
    CategorieProfessionnelleDto toDto(CategorieProfessionnelle entity);

    @Mapping(target = "enVigueur", ignore = true)
    VersionGrilleDto toDto(VersionGrille version);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "code", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "versions", ignore = true)
    @Mapping(target = "paieOrigine", ignore = true)
    @Mapping(target = "actif", ignore = true)
    @Mapping(target = "motifDesactivation", ignore = true)
    @Mapping(target = "dateCreation", ignore = true)
    @Mapping(target = "dateModification", ignore = true)
    void updateEntityFromDto(CategorieProfessionnelleDto dto, @MappingTarget CategorieProfessionnelle entity);
}
