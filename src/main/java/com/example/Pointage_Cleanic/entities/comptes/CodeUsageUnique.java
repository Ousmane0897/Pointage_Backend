package com.example.Pointage_Cleanic.entities.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.UsageCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Date;

/**
 * Code à usage unique (lot 1, §2.1) : activation d'un compte agent, second facteur, défi de
 * l'appareil. Modèle posé en 1g ; utilisé en 1k (double authentification, vérification du numéro)
 * et en 1m (activation).
 *
 * <p><b>Jamais de code en clair</b> : {@code hash} est le BCrypt du code, {@code defiHash} le sha256
 * du jeton d'étape remis au navigateur. Un code n'est jamais supprimé par l'application : il est
 * invalidé ({@code invalide}, {@code expireLe} ramené à maintenant) et l'index TTL l'efface.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "codes_usage_unique")
public class CodeUsageUnique {

    @Id
    private String id;

    private String compteId;
    private UsageCode usage;
    private String hash;
    private Date expireLe;
    private int essais;

    /** Empreinte sha256 (hex) du jeton d'étape remis au navigateur (lot 1 / 1k). */
    private String defiHash;
    /** Identifiant saisi à la connexion (verrouillage D6 sur le même identifiant). */
    private String identifiant;
    /** Numéro à vérifier (usage VERIFICATION_TELEPHONE) ; jamais le code. */
    private String telephoneCible;
    private Instant creeLe;
    /** Fin de validité du code (le document vit plus longtemps, pour le renvoi). */
    private Instant valableJusqua;
    private boolean invalide;
}
