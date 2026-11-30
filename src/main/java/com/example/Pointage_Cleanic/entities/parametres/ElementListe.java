package com.example.Pointage_Cleanic.entities.parametres;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Un élément d'une liste de choix (lot 1 / 1c, décision D7), collection {@code listes_choix} :
 * types de congé, modes de paiement, familles d'articles…
 *
 * <p>Même règle de date que les paramètres : {@code dateDebut} passée interdite hors migration.
 * Un élément ne se supprime pas : il se <b>clôture</b> ({@code dateFin}, exclue : à partir de
 * cette date il n'est plus proposé), avec un motif. {@code actif} vaut {@code false} dès qu'une
 * clôture est posée. Index : {@code (liste, code)} unique, {@code (liste, actif, ordre)}.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "listes_choix")
public class ElementListe {

    @Id
    private String id;

    private String liste;
    private String code;
    private String libelle;
    private int ordre;

    @Builder.Default
    private boolean actif = true;

    private LocalDate dateDebut;
    /** Premier jour où l'élément n'est plus proposé ; {@code null} : sans fin. */
    private LocalDate dateFin;

    /** Attributs propres à la liste (ex. compte comptable d'une famille d'articles). */
    private Map<String, Object> attributs;

    private String creePar;
    private LocalDateTime creeLe;
    private String motifCloture;
    private String cloturePar;
    private LocalDateTime clotureLe;

    @Version
    private Long version;

    /** Proposé à la date donnée. */
    public boolean valableLe(LocalDate date) {
        return !dateDebut.isAfter(date) && (dateFin == null || date.isBefore(dateFin));
    }
}
