package com.example.Pointage_Cleanic.Mapper.rh;
import com.example.Pointage_Cleanic.Mapper.DateMapper;

import com.example.Pointage_Cleanic.Dto.rh.AffectationSiteDto;
import com.example.Pointage_Cleanic.Dto.rh.ContactUrgenceDto;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeDto;
import com.example.Pointage_Cleanic.Dto.rh.EnfantEmployeDto;
import com.example.Pointage_Cleanic.entities.rh.AffectationSite;
import com.example.Pointage_Cleanic.entities.rh.ContactUrgence;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.EnfantEmploye;
import org.mapstruct.*;

import java.util.List;

@Mapper(componentModel = "spring", uses = DateMapper.class)
public interface DossierEmployeMapper {

    @Mapping(target = "photo", ignore = true)
    @Mapping(target = "photoFichierId", ignore = true)
    // Posées serveur (DossierEmployeService.horodaterCode), jamais acceptées du client.
    @Mapping(target = "dateCreationAgentId", ignore = true)
    @Mapping(target = "dateCreationAgentIdEstimee", ignore = true)
    @Mapping(target = "telephoneOrigine", ignore = true)
    @Mapping(target = "idsHistoriques", ignore = true)
    @Mapping(target = "version", ignore = true)
    DossierEmploye toEntity(DossierEmployeDto dto);

    @Mapping(target = "photoUrl", ignore = true)
    // 1d-2 : résolu à la lecture par le service (NomsSuperieurs), plus stocké sur la fiche.
    @Mapping(target = "superieurHierarchiqueNom", ignore = true)
    DossierEmployeDto toDto(DossierEmploye entity);

    // affectations + siteAffecte + enfants sont pilotés explicitement par le service
    // (remplacement complet de la liste + dérivation de siteAffecte / nombreEnfants),
    // pas par le merge partiel : on les ignore ici pour éviter les surprises de merge
    // de collection MapStruct.
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "photo", ignore = true)
    @Mapping(target = "photoFichierId", ignore = true)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "affectations", ignore = true)
    @Mapping(target = "siteAffecte", ignore = true)
    @Mapping(target = "enfants", ignore = true)
    @Mapping(target = "dateCreationAgentId", ignore = true)
    @Mapping(target = "dateCreationAgentIdEstimee", ignore = true)
    @Mapping(target = "telephoneOrigine", ignore = true)
    @Mapping(target = "idsHistoriques", ignore = true)
    @Mapping(target = "version", ignore = true)
    void updateEntityFromDto(DossierEmployeDto dto, @MappingTarget DossierEmploye entity);

    ContactUrgence toEntity(ContactUrgenceDto dto);

    ContactUrgenceDto toDto(ContactUrgence entity);

    /** {@code siteLibelleOrigine} : posé par la migration 0030 seulement, recopié par le service. */
    @Mapping(target = "siteLibelleOrigine", ignore = true)
    AffectationSite toEntity(AffectationSiteDto dto);

    AffectationSiteDto toDto(AffectationSite entity);

    List<AffectationSite> toAffectationEntities(List<AffectationSiteDto> dtos);

    EnfantEmploye toEntity(EnfantEmployeDto dto);

    EnfantEmployeDto toDto(EnfantEmploye entity);

    List<EnfantEmploye> toEnfantEntities(List<EnfantEmployeDto> dtos);
}