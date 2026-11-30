package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.rh.ParametresPaie;
import com.example.Pointage_Cleanic.entities.rh.TrancheIr;
import com.example.Pointage_Cleanic.repositories.rh.ParametresPaieRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class ParametresPaieParDefautMigration {

    private final ParametresPaieRepository parametresPaieRepository;
    private final MongoTemplate mongoTemplate;

    public void executer() {
        // Depuis 1c (ChangeUnit 0014), les paramètres de paie sont des paramètres datés et le
        // singleton est archivé : ne jamais le recréer (rejeu sur une base déjà migrée). La 0014
        // écrit les clés rh.paie.* avant d'archiver ; une simple lecture suffit (listCollections
        // est interdit dans la transaction de cette ChangeUnit).
        if (parametresPaieRepository.count() > 0
                || mongoTemplate.exists(Query.query(Criteria.where("cle").regex("^rh\\.paie\\.")), "parametres")) {
            return;
        }

        ParametresPaie params = ParametresPaie.builder()
                .tauxIpresGeneralSalarie(0.056)
                .tauxIpresGeneralEmployeur(0.084)
                .plafondIpresGeneral(432_000L)
                .tauxIpresComplementaireSalarie(0.024)
                .tauxIpresComplementaireEmployeur(0.036)
                .plafondIpresComplementaire(1_296_000L)
                .tauxCssPrestationsFamilialesEmployeur(0.07)
                .plafondCss(63_000L)
                .tauxAtMpDefaut(0.01)
                .montantTrimfMensuel(900L)
                .joursOuvrablesStandardMois(22)
                .baremeIr(List.of(
                        TrancheIr.builder().borneMin(0L).borneMax(630_000L).taux(0.0).build(),
                        TrancheIr.builder().borneMin(630_001L).borneMax(1_500_000L).taux(0.20).build(),
                        TrancheIr.builder().borneMin(1_500_001L).borneMax(4_000_000L).taux(0.30).build(),
                        TrancheIr.builder().borneMin(4_000_001L).borneMax(8_000_000L).taux(0.35).build(),
                        TrancheIr.builder().borneMin(8_000_001L).borneMax(13_500_000L).taux(0.37).build(),
                        TrancheIr.builder().borneMin(13_500_001L).borneMax(null).taux(0.40).build()
                ))
                .dateModification(Instant.now())
                .build();

        parametresPaieRepository.save(params);
        log.info("Paramètres de paie par défaut créés (taux Sénégal)");
    }
}