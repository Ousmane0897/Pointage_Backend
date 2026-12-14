package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Dto.rh.BesoinFormationDto;
import com.example.Pointage_Cleanic.Enum.rh.PrioriteBesoin;
import com.example.Pointage_Cleanic.Enum.rh.StatutBesoin;
import com.example.Pointage_Cleanic.Mapper.rh.BesoinFormationMapper;
import com.example.Pointage_Cleanic.entities.rh.BesoinFormation;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.repositories.rh.BesoinFormationRepository;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielEmployeLecture;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BesoinFormationService {

    private final BesoinFormationRepository besoinFormationRepository;
    private final BesoinFormationMapper besoinFormationMapper;
    private final ReferentielEmployeLecture referentielEmploye;

    /** Identité recopiée depuis la fiche du Personnel, 400 si elle n'existe pas (1d-2, catégorie B). */
    public BesoinFormationDto create(BesoinFormationDto dto) {
        BesoinFormation entity = besoinFormationMapper.toEntity(dto);
        recopierIdentite(entity, referentielEmploye.charger(dto.getEmployeId()));
        if (entity.getStatut() == null) entity.setStatut(StatutBesoin.IDENTIFIE);
        if (entity.getDateIdentification() == null) entity.setDateIdentification(LocalDate.now());
        return besoinFormationMapper.toDto(besoinFormationRepository.save(entity));
    }

    public BesoinFormationDto getById(String id) {
        return besoinFormationMapper.toDto(findEntity(id));
    }

    public List<BesoinFormationDto> search(String departement, PrioriteBesoin priorite, StatutBesoin statut) {
        List<BesoinFormation> list;
        if (departement != null && statut != null && priorite != null) {
            list = besoinFormationRepository.findByDepartementAndStatutAndPriorite(departement, statut, priorite);
        } else if (departement != null && statut != null) {
            list = besoinFormationRepository.findByDepartementAndStatut(departement, statut);
        } else if (departement != null && priorite != null) {
            list = besoinFormationRepository.findByDepartementAndPriorite(departement, priorite);
        } else if (departement != null) {
            list = besoinFormationRepository.findByDepartement(departement);
        } else if (statut != null) {
            list = besoinFormationRepository.findByStatut(statut);
        } else if (priorite != null) {
            list = besoinFormationRepository.findByPriorite(priorite);
        } else {
            list = besoinFormationRepository.findAll();
        }
        return list.stream().map(besoinFormationMapper::toDto).collect(Collectors.toList());
    }

    public List<BesoinFormationDto> getByEmploye(String employeId) {
        return besoinFormationRepository.findByEmployeId(employeId).stream()
                .map(besoinFormationMapper::toDto).collect(Collectors.toList());
    }

    public BesoinFormationDto update(String id, BesoinFormationDto dto) {
        BesoinFormation existing = findEntity(id);
        besoinFormationMapper.updateEntityFromDto(dto, existing);
        return besoinFormationMapper.toDto(besoinFormationRepository.save(existing));
    }

    public BesoinFormationDto changerStatut(String id, StatutBesoin statut) {
        BesoinFormation existing = findEntity(id);
        existing.setStatut(statut);
        return besoinFormationMapper.toDto(besoinFormationRepository.save(existing));
    }

    public void delete(String id) {
        besoinFormationRepository.delete(findEntity(id));
    }

    /** Identité d'un besoin recopiée depuis la fiche (aussi pour les besoins issus d'une évaluation). */
    public static void recopierIdentite(BesoinFormation besoin, DossierEmploye fiche) {
        besoin.setEmployeId(fiche.getId());
        besoin.setMatricule(fiche.getMatricule());
        besoin.setNom(fiche.getNom());
        besoin.setPrenom(fiche.getPrenom());
        besoin.setDepartement(fiche.getDepartement());
    }

    private BesoinFormation findEntity(String id) {
        return besoinFormationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Besoin de formation introuvable : " + id));
    }
}