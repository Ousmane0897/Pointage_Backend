package com.example.Pointage_Cleanic.entities.rh;

import com.example.Pointage_Cleanic.Enum.rh.TypePaiement;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Mode de paiement du salaire d'une personne (lot 1 / 1f, Q15) : remplace les champs {@code rib} et
 * {@code banque} de la fiche et de la grille. {@code compte} = RIB (virement) ou numéro (mobile money).
 * Protégé par {@code SALAIRES} dans les DTO.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class ModePaiement {
    private TypePaiement type;
    private String compte;
    private String banque;
}
