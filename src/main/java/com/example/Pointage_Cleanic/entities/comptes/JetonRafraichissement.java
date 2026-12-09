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
 * Jeton de rafraîchissement (lot 1 / 1g, F018), porté par le cookie HttpOnly {@code pointic_rt}.
 * Seule l'empreinte SHA-256 du jeton est stockée.
 *
 * <ul>
 *   <li>rotation à chaque usage : le jeton utilisé reçoit {@code utiliseLe} et l'id de son
 *       successeur ;</li>
 *   <li>période de grâce (C3, paramètre {@code securite.jeton.graceRafraichissement}) : un jeton
 *       déjà utilisé, présenté de nouveau dans ce délai (deux onglets), renvoie <b>le même</b>
 *       successeur, conservé chiffré dans {@code successeurChiffre} ; au-delà, c'est une
 *       réutilisation et toute la {@code famille} est révoquée ;</li>
 *   <li>{@code debutSession} et {@code derniereActivite} sont portés de jeton en jeton dans la
 *       famille ;</li>
 *   <li>{@code expireLe} porte l'index TTL : MongoDB efface le document à cette date.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "jetons_rafraichissement")
public class JetonRafraichissement {

    @Id
    private String id;

    private String compteId;
    private String famille;
    private String hash;
    private Instant creeLe;
    private Instant debutSession;
    private Instant derniereActivite;
    private Date expireLe;

    private Instant utiliseLe;
    private String successeurId;
    private String successeurChiffre;

    private boolean revoque;
    private String motifRevocation;
}
