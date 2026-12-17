package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.exception.ParametreException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Catalogue des listes de choix (lot 1 / 1c, D7) : quelles listes existent, à quel module elles
 * appartiennent (droit de lecture) et quels attributs portent leurs éléments. Les éléments sont
 * des données ({@code listes_choix}).
 *
 * <p>Lot 1 : le moteur, plus les listes des fiches minimales (D7). Les enums métier extensibles y
 * migrent au fil des lots ; les enums de statut restent du code.
 */
@Component("catalogueListes")
public class CatalogueListes {

    /** Une liste du catalogue. */
    public record DefinitionListe(String id, String libelle, String module, List<String> attributs) {
        public DefinitionListe {
            attributs = attributs == null ? List.of() : List.copyOf(attributs);
        }
    }

    private static final List<DefinitionListe> LISTES = List.of(
            new DefinitionListe("entreprise.modesPaiement", "Modes de paiement", "entreprise", List.of()),
            new DefinitionListe("entreprise.motifsDesactivation", "Motifs de désactivation", "entreprise", List.of()),
            new DefinitionListe("entreprise.motifsAnnulation", "Motifs d'annulation", "entreprise", List.of()),
            // Lot 1 / 1f (D8) : conditions de paiement d'un fournisseur ; le CDC n'en donne pas les
            // valeurs, la liste reste vide jusqu'à sa saisie dans « Seuils et listes ».
            new DefinitionListe("entreprise.conditionsPaiement", "Conditions de paiement des fournisseurs", "entreprise", List.of()),
            new DefinitionListe("stock.famillesArticles", "Familles d'articles", "stock", List.of("compteComptable")),
            new DefinitionListe("stock.typesMagasin", "Types de magasin", "stock", List.of()));

    private final Map<String, DefinitionListe> parId;

    public CatalogueListes() {
        Map<String, DefinitionListe> m = new LinkedHashMap<>();
        LISTES.forEach(l -> {
            CatalogueParametres.verifierModule(l.module());
            m.put(l.id(), l);
        });
        this.parId = Map.copyOf(m);
    }

    public DefinitionListe definition(String liste) {
        DefinitionListe d = parId.get(liste);
        if (d == null) {
            throw ParametreException.inconnu("Liste de choix inconnue : " + liste);
        }
        return d;
    }

    /** Module d'une liste, pour le contrôle de lecture ({@code @droits.peutLireParametres}). */
    public String module(String liste) {
        DefinitionListe d = parId.get(liste);
        return d == null ? null : d.module();
    }

    public List<DefinitionListe> duModule(String module) {
        CatalogueParametres.verifierModule(module);
        return LISTES.stream().filter(l -> l.module().equals(module)).toList();
    }

    public List<DefinitionListe> toutes() {
        return LISTES;
    }
}
