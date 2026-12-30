package com.example.Pointage_Cleanic.configurations;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Tâches planifiées ({@code @Scheduled}) : actives par défaut, coupées par
 * {@code planification.active=false}.
 * <p>
 * Les tests la coupent ({@code src/test/resources/config/application.yml}) : un contexte
 * Spring gardé en cache par le framework de test garderait sinon ses tâches actives
 * (détection des alertes Terrain, bascule des statuts d'affectation, purges) pendant toute
 * la suite, ce qui coûte de la mémoire et du temps et écrit dans la base partagée des tests.
 * Les tests de ces tâches appellent la méthode eux-mêmes ; un test qui vérifie la
 * planification elle-même la réactive par {@code planification.active=true}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "planification.active", havingValue = "true", matchIfMissing = true)
public class PlanificationConfig {
}
