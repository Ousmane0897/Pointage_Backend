package com.example.Pointage_Cleanic.configurations;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Planification (1k) : active par défaut (prod, dev), coupée par
 * {@code planification.active=false} (tests). Contexte minimal, sans Mongo.
 */
class PlanificationConfigTest {

    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
            .withUserConfiguration(PlanificationConfig.class);

    @Test
    void planificationActiveParDefaut() {
        contexte.run(c -> assertThat(c).hasSingleBean(ScheduledAnnotationBeanPostProcessor.class));
    }

    @Test
    void planificationActiveExplicitement() {
        contexte.withPropertyValues("planification.active=true")
                .run(c -> assertThat(c).hasSingleBean(ScheduledAnnotationBeanPostProcessor.class));
    }

    @Test
    void planificationCoupeeParLaPropriete() {
        contexte.withPropertyValues("planification.active=false")
                .run(c -> assertThat(c).doesNotHaveBean(ScheduledAnnotationBeanPostProcessor.class));
    }
}
