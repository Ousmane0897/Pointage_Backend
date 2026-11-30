package com.example.Pointage_Cleanic.Mapper.terrain;

import com.example.Pointage_Cleanic.Dto.terrain.AlerteTerrainDto;
import com.example.Pointage_Cleanic.Dto.terrain.ParametresEscaladeDto;
import com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain;
import com.example.Pointage_Cleanic.entities.terrain.ParametresEscalade;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AlerteTerrainMapper {

    AlerteTerrainDto toDto(AlerteTerrain entity);

    /** Lecture des paramètres d'escalade (datés depuis 1c) : les champs de version sont posés par le service. */
    @Mapping(target = "dateEffet", ignore = true)
    @Mapping(target = "motif", ignore = true)
    @Mapping(target = "prochaineDateEffet", ignore = true)
    ParametresEscaladeDto toDto(ParametresEscalade entity);
}