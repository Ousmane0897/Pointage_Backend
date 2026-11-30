package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.repositories.parametres.ParametreRepository;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.DefinitionParametre;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.services.parametres.ValeursParametres;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Seul chemin d'écriture d'une version de paramètre <b>sans contrôle de date d'effet</b>
 * (lot 1 / 1c, D7 : « une date d'effet passée est interdite hors migration »). Réservé aux
 * migrations (ChangeUnits) et aux tests ; l'auteur est {@value #AUTEUR}.
 *
 * <p>La valeur est contrôlée par le catalogue (type, bornes), comme une saisie. Rejouable : si une
 * version non annulée existe déjà pour {@code (cle, dateEffet)}, rien n'est écrit.
 */
@Component
@RequiredArgsConstructor
public class EcrivainParametresMigration {

    public static final String AUTEUR = "migration";

    /** Date d'effet des reprises de l'existant : couvre tout l'historique (D7). */
    public static final LocalDate DEBUT_HISTORIQUE = LocalDate.of(2000, 1, 1);

    private final ParametreRepository repository;
    private final CatalogueParametres catalogue;
    private final ParametreService parametreService;
    private final Clock clock;

    /** @return vrai si la version a été écrite, faux si elle existait déjà */
    public boolean ecrire(String cle, Object valeur, LocalDate dateEffet, OrigineVersion origine, String motif) {
        DefinitionParametre d = catalogue.definition(cle);
        if (repository.existsByCleAndDateEffetAndAnnuleeFalse(cle, dateEffet)) {
            return false;
        }
        repository.save(Parametre.builder()
                .cle(cle)
                .valeur(ValeursParametres.normaliser(d, valeur))
                .dateEffet(dateEffet)
                .saisiPar(AUTEUR)
                .saisiParNom(AUTEUR)
                .saisiLe(LocalDateTime.now(clock))
                .motif(motif)
                .origine(origine)
                .annulee(false)
                .build());
        parametreService.invalider(cle);
        return true;
    }

    /** Une version existe-t-elle déjà pour cette clé (reprise déjà faite) ? */
    public boolean dejaRenseigne(String cle) {
        return !repository.findByCleOrderByDateEffetAsc(cle).isEmpty();
    }
}
