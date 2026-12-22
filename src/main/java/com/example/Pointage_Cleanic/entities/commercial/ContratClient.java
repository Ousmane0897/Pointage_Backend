package com.example.Pointage_Cleanic.entities.commercial;

import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.Enum.pieces.StatutPiece;
import com.example.Pointage_Cleanic.entities.pieces.AuteurInstantane;
import com.example.Pointage_Cleanic.entities.pieces.Piece;
import com.example.Pointage_Cleanic.entities.pieces.PieceBase;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Contrat client minimal (lot 1 / 1f, D8, CDC §9) : pièce {@code CTR} (D4), numéro attribué à la
 * validation. Le client est lu dans {@code clients} par identifiant (raison sociale en instantané
 * écrit par le serveur), les sites dans {@code sites_clients}. Montant mensuel HT protégé par
 * {@code CA_SITES} dans le DTO. Pas de suppression : un brouillon s'abandonne, un contrat en cours
 * se termine ou s'annule (motif).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = ContratClient.COLLECTION)
public class ContratClient implements Piece {

    public static final String COLLECTION = "contrats_clients";

    @Id
    private String id;

    @Version
    private Long version;

    private PieceBase piece;

    @Builder.Default
    private StatutContrat statut = StatutContrat.BROUILLON;

    private String clientId;
    /** Instantanés écrits par le serveur à la création et à chaque modification du brouillon. */
    private String clientCode;
    private String clientRaisonSociale;

    @Builder.Default
    private List<SiteContrat> sites = new ArrayList<>();

    private String prestations;
    /** FCFA, HT, par mois. */
    private Long montantMensuelHt;
    private LocalDate dateDebut;
    private Integer dureeMois;
    private boolean reconductionTacite;
    private Integer preavisJours;
    private String clauseRevision;
    private Integer delaiPaiementJours;
    /** Facultatifs (D8). */
    private String penaliteRetard;
    private Integer volumeHeuresMensuel;

    /** Fin du contrat (statut TERMINE) : date, motif, auteur. */
    private LocalDate dateFin;
    private String motifFin;
    private AuteurInstantane terminePar;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Override
    public StatutPiece statutPiece() {
        return statut == null ? StatutPiece.BROUILLON : statut.statutPiece();
    }

    @Override
    public String siteIdPiece() {
        return sites == null || sites.isEmpty() ? null : sites.get(0).getSiteId();
    }

    @Override
    public long montantPiece() {
        return montantMensuelHt == null ? 0L : montantMensuelHt;
    }
}
