package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.exception.ParametreException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Catalogue des paramètres (lot 1 / 1c, D7) : <b>le catalogue est du code, les valeurs sont des
 * données</b> (collection {@code parametres}). Les entrées sont déclarées dans
 * {@link DefinitionsParametres}, une par règle chiffrée.
 */
@Component
public class CatalogueParametres {

    /** Modules propriétaires connus ; un module inconnu dans une requête donne 404. */
    public static final Set<String> MODULES = Set.of("entreprise", "rh", "terrain", "stock", "productionChimie", "securite", "fichiers", "notifications");

    private final Map<String, DefinitionParametre> parCle;

    @Autowired
    public CatalogueParametres() {
        this(DefinitionsParametres.toutes());
    }

    /** Catalogue explicite (tests). */
    public CatalogueParametres(Collection<DefinitionParametre> definitions) {
        Map<String, DefinitionParametre> m = new LinkedHashMap<>();
        for (DefinitionParametre d : definitions) {
            if (!MODULES.contains(d.module())) {
                throw new IllegalStateException("Module inconnu pour " + d.cle() + " : " + d.module());
            }
            if (m.put(d.cle(), d) != null) {
                throw new IllegalStateException("Clé déclarée deux fois au catalogue : " + d.cle());
            }
            if (d.valeurParDefaut() != null) {
                ValeursParametres.normaliser(d, d.valeurParDefaut()); // un défaut hors bornes est un bug de code
            }
        }
        this.parCle = Map.copyOf(m);
        this.ordre = List.copyOf(m.keySet());
    }

    private final List<String> ordre;

    public DefinitionParametre definition(String cle) {
        DefinitionParametre d = parCle.get(cle);
        if (d == null) {
            throw ParametreException.inconnu("Paramètre inconnu : " + cle);
        }
        return d;
    }

    public boolean existe(String cle) {
        return parCle.containsKey(cle);
    }

    public List<DefinitionParametre> duModule(String module) {
        verifierModule(module);
        return ordre.stream().map(parCle::get).filter(d -> d.module().equals(module)).toList();
    }

    public List<DefinitionParametre> toutes() {
        return ordre.stream().map(parCle::get).toList();
    }

    public static void verifierModule(String module) {
        if (module == null || !MODULES.contains(module)) {
            throw ParametreException.inconnu("Module de paramètres inconnu : " + module);
        }
    }
}
