package com.example.Pointage_Cleanic.entities.sms;

import com.example.Pointage_Cleanic.Enum.sms.StatutSms;
import com.example.Pointage_Cleanic.Enum.sms.UsageSms;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Date;

/**
 * Journal des SMS envoyés (lot 1 / 1k, écart 2 accepté le 28/12) : <b>jamais le texte du
 * message</b> (il peut porter un code), ni le numéro en clair : numéro masqué pour l'affichage,
 * empreinte (HMAC) pour compter les envois par numéro. Sert aux limites d'envoi et au suivi du
 * coût. Conservé 30 jours (durée technique de D15, index TTL sur {@code expireLe}).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = SmsEnvoye.COLLECTION)
public class SmsEnvoye {

    public static final String COLLECTION = "sms_envoyes";

    @Id
    private String id;

    private Instant le;
    private String compteId;
    private UsageSms usage;
    private String numeroMasque;
    private String numeroEmpreinte;
    private String fournisseur;
    private StatutSms statut;
    private String referenceFournisseur;
    private String erreur;
    /** Référence interne (notification, défi), jamais le contenu. */
    private String reference;
    private Date expireLe;
}
