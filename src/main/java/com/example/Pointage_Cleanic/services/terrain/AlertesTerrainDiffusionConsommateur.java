package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Mapper.terrain.AlerteTerrainMapper;
import com.example.Pointage_Cleanic.entities.evenements.EvenementDomaine;
import com.example.Pointage_Cleanic.repositories.terrain.AlerteTerrainRepository;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Diffusion {@code /topic/alertes-terrain} d'une alerte créée, escaladée ou résolue (lot 1 / 1k), après enregistrement. */
@Component
@RequiredArgsConstructor
public class AlertesTerrainDiffusionConsommateur implements ConsommateurEvenement {

    public static final String NOM = "alertes-terrain-diffusion";
    static final Set<String> TYPES = Set.of(TypesEvenement.ALERTE_TERRAIN_OUVERTE,
            TypesEvenement.ALERTE_TERRAIN_ESCALADEE, TypesEvenement.ALERTE_TERRAIN_RESOLUE);

    private final AlerteTerrainRepository repository;
    private final AlerteTerrainMapper mapper;
    private final TerrainNotificationService notification;

    @Override
    public String nom() {
        return NOM;
    }

    @Override
    public Set<String> types() {
        return TYPES;
    }

    @Override
    public boolean effetsExternes() {
        return true;
    }

    @Override
    public void traiter(EvenementDomaine evt) {
        repository.findById(evt.getAgregatId()).ifPresent(a -> notification.diffuserAlerte(mapper.toDto(a)));
    }
}
