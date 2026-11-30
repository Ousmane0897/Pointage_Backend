package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.repositories.parametres.ParametreRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link ParametreService} réel sur un dépôt en mémoire, pour les tests unitaires des services
 * qui lisent un paramètre daté (lot 1 / 1c) : sans version, il renvoie les défauts du catalogue
 * réel ; {@link #fixer} écrit une version (comme une migration).
 */
public final class ParametresDeTest {

    private final List<Parametre> base = new ArrayList<>();
    private final ParametreService service;

    private ParametresDeTest(Clock clock) {
        ParametreRepository repository = mock(ParametreRepository.class);
        when(repository.findByCleOrderByDateEffetAsc(anyString())).thenAnswer(inv -> base.stream()
                .filter(p -> p.getCle().equals(inv.getArgument(0)))
                .sorted(Comparator.comparing(Parametre::getDateEffet)).toList());
        @SuppressWarnings("unchecked")
        ObjectProvider<VerrouPeriodePaie> verrou = mock(ObjectProvider.class);
        service = new ParametreService(repository, new CatalogueParametres(), mock(ExecuteurTransactionnel.class),
                mock(JournalAudit.class), mock(CurrentUserProvider.class), clock, verrou, new ObjectMapper());
    }

    /** Service qui renvoie les défauts du catalogue (horloge système). */
    public static ParametresDeTest defauts() {
        return new ParametresDeTest(Clock.systemUTC());
    }

    public static ParametresDeTest defauts(Clock clock) {
        return new ParametresDeTest(clock);
    }

    /** Écrit {@code valeur} pour {@code cle} depuis le 01/01/2000 (valeur unique pour le test). */
    public ParametresDeTest fixer(String cle, Object valeur) {
        return fixer(cle, valeur, LocalDate.of(2000, 1, 1));
    }

    public ParametresDeTest fixer(String cle, Object valeur, LocalDate dateEffet) {
        DefinitionParametre d = new CatalogueParametres().definition(cle);
        base.add(Parametre.builder().id("t" + base.size()).cle(cle).valeur(ValeursParametres.normaliser(d, valeur))
                .dateEffet(dateEffet).origine(OrigineVersion.MIGRATION).annulee(false).build());
        service.invalider(cle);
        return this;
    }

    public ParametreService service() {
        return service;
    }
}
