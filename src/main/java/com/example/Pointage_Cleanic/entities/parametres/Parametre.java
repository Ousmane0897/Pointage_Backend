package com.example.Pointage_Cleanic.entities.parametres;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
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

/**
 * Une <b>version datée</b> d'un paramètre (lot 1 / 1c, décision D7), collection {@code parametres}.
 *
 * <p>Règles :
 * <ul>
 *   <li>une version ne s'édite jamais : une évolution est une nouvelle version datée, une erreur
 *       s'annule (règle 5 du CDC) ;</li>
 *   <li>une version dont la date d'effet est atteinte est immuable ; une version future peut
 *       être annulée, avec un motif ;</li>
 *   <li>une date d'effet passée n'est écrite que par une migration (origine {@code MIGRATION} ou
 *       {@code PROPOSITION_CDC}) ;</li>
 *   <li>index unique {@code (cle, dateEffet)} sur les versions non annulées
 *       ({@code IndexesAttendus}, ChangeUnit 0110) : {@code annulee} est donc toujours écrit.</li>
 * </ul>
 * La clé et son type sont décrits par le catalogue, qui est du code ; la valeur est une donnée.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Document(collection = "parametres")
public class Parametre {

    @Id
    private String id;

    private String cle;

    /** Valeur normalisée selon le type du catalogue (voir {@code TypeParametre}). */
    private Object valeur;

    private LocalDate dateEffet;

    /** Identifiant de l'auteur (compte, ou {@code "migration"}). */
    private String saisiPar;
    private String saisiParNom;
    private LocalDateTime saisiLe;
    private String motif;
    private OrigineVersion origine;

    private boolean annulee;
    private Annulation annulation;

    @Version
    private Long version;

    /** Annulation d'une version future : qui, quand, pourquoi. */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Annulation {
        private String par;
        private String parNom;
        private LocalDateTime le;
        private String motif;
    }
}
