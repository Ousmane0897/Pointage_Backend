package com.example.Pointage_Cleanic.entities.tiers;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Contact d'un client ou d'un fournisseur (lot 1 / 1f, D8) : personne au siège du tiers. Le
 * « contact sur place » d'un site reste sur le site ({@code ContactClient}). Pas de masquage : le
 * CDC §14 ne protège que la géolocalisation, les photos et la santé (vérification de 1d, écart 4).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContactTiers {
    private String nom;
    private String fonction;
    private String telephone;
    private String email;
}
