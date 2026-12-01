package com.example.Pointage_Cleanic.entities.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.UsageCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;

/**
 * Code à usage unique (lot 1, §2.1) : activation d'un compte agent, second facteur, défi de
 * l'appareil. Modèle posé en 1g ; l'envoi par SMS arrive en 1k (double authentification) et en 1m
 * (activation). Seule l'empreinte du code est stockée ; {@code expireLe} porte l'index TTL.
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
}
