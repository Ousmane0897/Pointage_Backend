package com.example.Pointage_Cleanic.entities.comptes;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Date;

/**
 * Échecs de connexion par <b>identifiant saisi</b> (lot 1 / 1g, D6) : au bout de
 * {@code securite.connexion.echecsAvantBlocage} échecs dans la fenêtre, l'identifiant est verrouillé
 * pendant {@code securite.connexion.dureeBlocage}. Compté aussi pour un e-mail inconnu, qui suit
 * ainsi le même parcours qu'un compte existant. {@code expireLe} porte l'index TTL.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "tentatives_connexion")
public class TentativeConnexion {

    /** Identifiant saisi, normalisé. */
    @Id
    private String id;

    private int echecs;
    private Instant premierEchecLe;
    private Instant verrouilleJusqua;
    private Date expireLe;
}
