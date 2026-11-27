package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.TypeParametre;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Une entrée du catalogue des paramètres (lot 1 / 1c, D7) : une règle chiffrée, décrite en code.
 *
 * @param cle               identifiant stable, préfixé par le module ({@code "stock.valorisation.seuilDerivePct"})
 * @param libelle           libellé affiché dans « Seuils et listes »
 * @param module            module propriétaire : {@code entreprise}, {@code rh}, {@code terrain},
 *                          {@code stock}, {@code productionChimie} (lecture réservée aux comptes
 *                          qui ont un droit du module, sauf {@code entreprise})
 * @param type              type de la valeur
 * @param unite             unité affichée ({@code "%"}, {@code "min"}, {@code "F"}…), ou {@code null}
 * @param min               borne basse (types numériques), ou {@code null}
 * @param max               borne haute (types numériques), ou {@code null}
 * @param valeurParDefaut   valeur lue tant qu'aucune version n'existe (neutre pour l'identité de
 *                          l'entreprise : les valeurs propres à un client sont des données)
 * @param valeursPermises   valeurs d'un {@code ENUM}, sinon liste vide
 * @param dateReference     date à laquelle les calculs lisent la valeur (documentation, affichée)
 * @param premierDuMois     date d'effet imposée au 1er d'un mois (paie, CDC §5.7)
 * @param editableDansSeuils vrai si « Seuils et listes » la saisit ; faux pour un composite saisi
 *                          dans l'écran de son module
 * @param ecranModule       route front de l'écran de module qui saisit un composite, ou {@code null}
 * @param controle          contrôle supplémentaire d'une valeur composite (lève
 *                          {@code IllegalArgumentException}), ou {@code null}
 */
public record DefinitionParametre(
        String cle,
        String libelle,
        String module,
        TypeParametre type,
        String unite,
        Double min,
        Double max,
        Object valeurParDefaut,
        List<String> valeursPermises,
        String dateReference,
        boolean premierDuMois,
        boolean editableDansSeuils,
        String ecranModule,
        Consumer<Object> controle
) {

    /** Droit de saisie déclaré (D9) ; branché en 1g, d'ici là la saisie est réservée au super-admin. */
    public static final String DROIT_SAISIE = "parametres.seuils";

    public DefinitionParametre {
        Objects.requireNonNull(cle, "cle");
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(type, "type");
        valeursPermises = valeursPermises == null ? List.of() : List.copyOf(valeursPermises);
        if (!cle.startsWith(module + ".")) {
            throw new IllegalArgumentException("La clé " + cle + " doit commencer par son module " + module);
        }
    }

    public static Builder de(String cle, String module, TypeParametre type) {
        return new Builder(cle, module, type);
    }

    /** Construction lisible des entrées du catalogue. */
    public static final class Builder {
        private final String cle;
        private final String module;
        private final TypeParametre type;
        private String libelle;
        private String unite;
        private Double min;
        private Double max;
        private Object defaut;
        private List<String> permises = List.of();
        private String dateReference = "date de création de la pièce";
        private boolean premierDuMois;
        private boolean editable = true;
        private String ecranModule;
        private Consumer<Object> controle;

        private Builder(String cle, String module, TypeParametre type) {
            this.cle = cle;
            this.module = module;
            this.type = type;
            this.editable = type.estScalaire();
        }

        public Builder libelle(String v) { this.libelle = v; return this; }
        public Builder unite(String v) { this.unite = v; return this; }
        public Builder bornes(Double mini, Double maxi) { this.min = mini; this.max = maxi; return this; }
        public Builder defaut(Object v) { this.defaut = v; return this; }
        public Builder permises(String... v) { this.permises = List.of(v); return this; }
        public Builder lueA(String v) { this.dateReference = v; return this; }
        public Builder premierDuMois() { this.premierDuMois = true; return this; }
        public Builder saisieDansModule(String route) { this.editable = false; this.ecranModule = route; return this; }
        public Builder controle(Consumer<Object> c) { this.controle = c; return this; }

        public DefinitionParametre construire() {
            return new DefinitionParametre(cle, libelle == null ? cle : libelle, module, type, unite, min, max,
                    defaut, permises, dateReference, premierDuMois, editable, ecranModule, controle);
        }
    }
}
