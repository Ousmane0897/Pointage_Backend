package com.example.Pointage_Cleanic.Dto.comptes;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Nouveau mot de passe provisoire fixé par l'administration (à changer à la connexion suivante). */
public record MotDePasseRequest(@NotNull @Size(min = 8, message = "Le mot de passe doit contenir au moins 8 caractères.") String motDePasse) {
}
