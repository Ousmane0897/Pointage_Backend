package com.example.Pointage_Cleanic.architecture;

import com.example.Pointage_Cleanic.entities.notifications.Notification;
import com.example.Pointage_Cleanic.services.evenements.ConsommateurEvenement;
import com.example.Pointage_Cleanic.services.notifications.ProductionNotifications;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D14 (lot 1 / 1k) : les notifications ne sont produites <b>que par des consommateurs
 * d'événements</b>. Seule une classe qui implémente {@link ConsommateurEvenement} appelle
 * {@link ProductionNotifications#notifier} ; aucun service métier ne construit une
 * {@link Notification} lui-même (hors du module des notifications et du DTO de lecture).
 * C'est la forme que prend la règle 3 (un module publie un événement, il n'écrit pas chez un autre)
 * pour les notifications.
 */
class NotificationsParConsommateursArchTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importer() {
        classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.example.Pointage_Cleanic");
    }

    /**
     * Le modèle importé (tout le code et les classes qu'il référence, ≈ 116 Mo mesurés le 29/12) est
     * libéré après la classe : gardé dans un champ statique, il restait en mémoire jusqu'à la fin de la
     * suite (tas de 512 Mo, outillage.md §2.6).
     */
    @AfterAll
    static void liberer() {
        classes = null;
    }

    @Test
    void seuls_les_consommateurs_appellent_la_production_des_notifications() {
        Set<String> fautifs = new TreeSet<>();
        classes.forEach(c -> c.getMethodCallsFromSelf().stream()
                .filter(appel -> appel.getTargetOwner().isEquivalentTo(ProductionNotifications.class))
                .filter(appel -> appel.getName().equals("notifier"))
                .map(JavaAccess::getOriginOwner)
                .filter(origine -> !origine.isAssignableTo(ConsommateurEvenement.class))
                .forEach(origine -> fautifs.add(origine.getName())));
        assertThat(fautifs).as("appels de ProductionNotifications.notifier hors d'un consommateur").isEmpty();
    }

    @Test
    void aucune_notification_construite_hors_du_module_des_notifications() {
        Set<String> fautifs = new TreeSet<>();
        classes.forEach(c -> c.getConstructorCallsFromSelf().stream()
                .filter(appel -> appel.getTargetOwner().isEquivalentTo(Notification.class)
                        || appel.getTargetOwner().getName().equals(Notification.class.getName() + "$NotificationBuilder"))
                .map(JavaAccess::getOriginOwner)
                .filter(origine -> !origine.getPackageName().endsWith(".notifications"))
                .forEach(origine -> fautifs.add(origine.getName())));
        assertThat(fautifs).as("notifications construites hors du module").isEmpty();
    }
}
