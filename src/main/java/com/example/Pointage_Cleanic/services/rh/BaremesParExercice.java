package com.example.Pointage_Cleanic.services.rh;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Barèmes de congés <b>exercice par exercice</b>, pour un calcul de solde (lot 1 / 1c, D7).
 *
 * <p>Le barème de l'exercice N est celui en vigueur au {@code min(aujourd'hui, 31/12/N)} : un
 * exercice clos garde le barème de son époque, l'exercice en cours prend le barème du jour. Avant
 * 1c, un seul barème courant valait pour tous les exercices ; avec une seule version (la reprise
 * de l'existant, datée du 01/01/2000), le résultat est identique.
 *
 * <p>Chaque exercice n'est lu qu'une fois par calcul ({@code getSoldes} parcourt N employés) : même
 * discipline qu'avant, une lecture par exercice et non par employé.
 */
public final class BaremesParExercice {

    private final LocalDate aujourdhui;
    private final Function<LocalDate, BaremeConges> lecture;
    private final Map<Integer, BaremeConges> parAnnee = new HashMap<>();

    public BaremesParExercice(LocalDate aujourdhui, Function<LocalDate, BaremeConges> lecture) {
        this.aujourdhui = aujourdhui;
        this.lecture = lecture;
    }

    /** Le même barème pour tous les exercices (tests). */
    public static BaremesParExercice constant(BaremeConges bareme) {
        return new BaremesParExercice(LocalDate.MAX, d -> bareme);
    }

    public BaremeConges pour(int annee) {
        return parAnnee.computeIfAbsent(annee, a -> {
            LocalDate finExercice = LocalDate.of(a, 12, 31);
            return lecture.apply(finExercice.isBefore(aujourdhui) ? finExercice : aujourdhui);
        });
    }
}
