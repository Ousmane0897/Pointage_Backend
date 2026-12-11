package com.example.Pointage_Cleanic.Mapper.rh;
import com.example.Pointage_Cleanic.Mapper.DateMapper;

import com.example.Pointage_Cleanic.Dto.rh.SanctionDto;
import com.example.Pointage_Cleanic.entities.rh.Sanction;
import org.mapstruct.*;

@Mapper(componentModel = "spring", uses = DateMapper.class)
public interface SanctionMapper {

    /** Identité et auteur jamais pris de la requête (1d-2, catégorie B) : recopiés par le service. */
    @Mapping(target = "matricule", ignore = true)
    @Mapping(target = "nom", ignore = true)
    @Mapping(target = "prenom", ignore = true)
    @Mapping(target = "departement", ignore = true)
    @Mapping(target = "creeParId", ignore = true)
    @Mapping(target = "creeParNom", ignore = true)
    Sanction toEntity(SanctionDto dto);

    SanctionDto toDto(Sanction entity);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employeId", ignore = true)
    @Mapping(target = "dateCreation", ignore = true)
    @Mapping(target = "creeParId", ignore = true)
    @Mapping(target = "creeParNom", ignore = true)
    @Mapping(target = "matricule", ignore = true)
    @Mapping(target = "nom", ignore = true)
    @Mapping(target = "prenom", ignore = true)
    @Mapping(target = "departement", ignore = true)
    void updateEntityFromDto(SanctionDto dto, @MappingTarget Sanction entity);
}