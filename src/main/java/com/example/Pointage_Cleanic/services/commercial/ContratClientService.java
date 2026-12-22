package com.example.Pointage_Cleanic.services.commercial;

import com.example.Pointage_Cleanic.Dto.commercial.ContratClientDto;
import com.example.Pointage_Cleanic.Dto.commercial.SiteContratDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.Enum.pieces.TypePiece;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.entities.commercial.SiteContrat;
import com.example.Pointage_Cleanic.entities.pieces.Abandon;
import com.example.Pointage_Cleanic.entities.pieces.Annulation;
import com.example.Pointage_Cleanic.entities.pieces.AuteurInstantane;
import com.example.Pointage_Cleanic.entities.pieces.PieceBase;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.TransitionInterditeException;
import com.example.Pointage_Cleanic.repositories.commercial.ContratClientRepository;
import com.example.Pointage_Cleanic.security.FiltrePerimetre;
import com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.services.pieces.NumerotationService;
import com.example.Pointage_Cleanic.services.pieces.TraceurPieces;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielClientLecture;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import com.example.Pointage_Cleanic.services.tiers.RegleTiers;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Contrats clients minimaux (lot 1 / 1f, D8, écart 1) : pièce {@code CTR}.
 * <ul>
 *   <li>création et modification en brouillon (SAISIE {@code commercial.contrats}) : client actif lu
 *       par identifiant, sites du périmètre et du même client, instantanés écrits par le serveur ;</li>
 *   <li>validation (VALIDATION) : numéro {@code CTR-<exercice>-<NNNN>} attribué dans la transaction,
 *       statut EN_COURS ;</li>
 *   <li>fin (TERMINE, date et motif) ou annulation tracée (ANNULE, motif ≥ 10) d'un contrat en cours ;
 *       abandon d'un brouillon.</li>
 * </ul>
 * Chaque transition passe par {@link TraceurPieces} (audit et événement, dans la transaction).
 * Périmètre : un contrat est visible si l'un de ses sites l'est (ou s'il n'a pas encore de site).
 */
@Service
@RequiredArgsConstructor
public class ContratClientService {

    static final int TAILLE_MAX = 200;

    private final ContratClientRepository repository;
    private final MongoTemplate mongoTemplate;
    private final ReferentielClientLecture clients;
    private final FiltrePerimetre perimetre;
    private final ProtectionChampsSensibles protection;
    private final NumerotationService numerotation;
    private final TraceurPieces traceur;
    private final ExecuteurTransactionnel executeur;
    private final CurrentUserProvider currentUser;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PageResponse<ContratClientDto> lister(String q, String clientId, String siteId, StatutContrat statut,
                                                 int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAILLE_MAX),
                Sort.by(Sort.Direction.DESC, "createdAt")));
        if (q != null && !q.isBlank()) {
            String motif = ".*" + Pattern.quote(q.strip()) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("piece.numero").regex(motif, "i"),
                    Criteria.where("clientRaisonSociale").regex(motif, "i"),
                    Criteria.where("clientCode").regex(motif, "i"),
                    Criteria.where("prestations").regex(motif, "i")));
        }
        if (clientId != null && !clientId.isBlank()) {
            query.addCriteria(Criteria.where("clientId").is(clientId));
        }
        if (siteId != null && !siteId.isBlank()) {
            query.addCriteria(Criteria.where("sites.siteId").is(siteId));
        }
        if (statut != null) {
            query.addCriteria(Criteria.where("statut").is(statut));
        }
        if (perimetre.restreint()) {
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("sites.siteId").in(perimetre.siteIds()),
                    Criteria.where("sites").size(0)));
        }
        List<ContratClientDto> contenu = mongoTemplate.find(query, ContratClient.class).stream().map(this::enDto).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), ContratClient.class);
        return new PageResponse<>(contenu, total);
    }

    public ContratClientDto parId(String id) {
        return enDto(charger(id));
    }

    public ContratClientDto creer(ContratClientDto dto) {
        protection.proteger(dto, null);
        ContratClient enregistre = executeur.executer(() -> {
            LocalDateTime maintenant = LocalDateTime.now(clock);
            ContratClient c = ContratClient.builder()
                    .piece(PieceBase.builder().type(TypePiece.CTR).creePar(auteurCourant()).creeLe(maintenant).build())
                    .statut(StatutContrat.BROUILLON).createdAt(maintenant).updatedAt(maintenant).build();
            appliquer(dto, c);
            ContratClient sauve = repository.save(c);
            traceur.tracer(TypesEvenement.PIECE_CREEE, ActionAudit.CREATION, null, sauve, sauve.getStatut().name(),
                    null, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Modification d'un brouillon seulement (409 {@code TRANSITION_INTERDITE} sinon). */
    public ContratClientDto modifier(String id, ContratClientDto dto) {
        ContratClient enregistre = executeur.executer(() -> {
            ContratClient c = charger(id);
            verifierVersion(dto, c);
            exigerStatut(c, StatutContrat.BROUILLON, "modifié");
            protection.proteger(dto, c);
            Map<String, Object> avant = instantane(c);
            appliquer(dto, c);
            c.setUpdatedAt(LocalDateTime.now(clock));
            ContratClient sauve = repository.save(c);
            traceur.tracer(TypesEvenement.PIECE_MODIFIEE, ActionAudit.MODIFICATION, avant, sauve,
                    sauve.getStatut().name(), null, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Validation : client toujours actif, au moins un site, date de début ; numéro attribué. */
    public ContratClientDto valider(String id) {
        ContratClient enregistre = executeur.executer(() -> {
            ContratClient c = charger(id);
            exigerStatut(c, StatutContrat.BROUILLON, "validé");
            clients.chargerActif(c.getClientId());
            if (c.getSites() == null || c.getSites().isEmpty()) {
                throw new IllegalArgumentException("Un contrat se valide avec au moins un site");
            }
            if (c.getDateDebut() == null) {
                throw new IllegalArgumentException("Date de début obligatoire pour valider le contrat");
            }
            Map<String, Object> avant = instantane(c);
            LocalDateTime maintenant = LocalDateTime.now(clock);
            numerotation.numeroter(c.getPiece());
            c.getPiece().setValideePar(auteurCourant());
            c.getPiece().setValideeLe(maintenant);
            c.setStatut(StatutContrat.EN_COURS);
            c.setUpdatedAt(maintenant);
            ContratClient sauve = repository.save(c);
            traceur.tracer(TypesEvenement.PIECE_VALIDEE, ActionAudit.VALIDATION, avant, sauve,
                    sauve.getStatut().name(), null, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Fin d'un contrat en cours : date de fin (aujourd'hui par défaut, jamais avant le début), motif ≥ 10. */
    public ContratClientDto terminer(String id, LocalDate dateFin, String motif) {
        String m = RegleTiers.motif(motif);
        ContratClient enregistre = executeur.executer(() -> {
            ContratClient c = charger(id);
            exigerStatut(c, StatutContrat.EN_COURS, "terminé");
            LocalDate fin = dateFin != null ? dateFin : LocalDate.now(clock);
            if (c.getDateDebut() != null && fin.isBefore(c.getDateDebut())) {
                throw new IllegalArgumentException("La date de fin précède la date de début du contrat");
            }
            Map<String, Object> avant = instantane(c);
            c.setStatut(StatutContrat.TERMINE);
            c.setDateFin(fin);
            c.setMotifFin(m);
            c.setTerminePar(auteurCourant());
            c.setUpdatedAt(LocalDateTime.now(clock));
            ContratClient sauve = repository.save(c);
            traceur.tracer(TypesEvenement.PIECE_MODIFIEE, ActionAudit.MODIFICATION, avant, sauve,
                    sauve.getStatut().name(), m, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Annulation tracée d'un contrat en cours (saisi par erreur) : motif ≥ 10. */
    public ContratClientDto annuler(String id, String motif) {
        String m = RegleTiers.motif(motif);
        ContratClient enregistre = executeur.executer(() -> {
            ContratClient c = charger(id);
            exigerStatut(c, StatutContrat.EN_COURS, "annulé");
            Map<String, Object> avant = instantane(c);
            LocalDateTime maintenant = LocalDateTime.now(clock);
            c.getPiece().setAnnulation(Annulation.builder().par(auteurCourant()).le(maintenant).motif(m).build());
            c.setStatut(StatutContrat.ANNULE);
            c.setUpdatedAt(maintenant);
            ContratClient sauve = repository.save(c);
            traceur.tracer(TypesEvenement.PIECE_ANNULEE, ActionAudit.ANNULATION, avant, sauve,
                    sauve.getStatut().name(), m, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Abandon d'un brouillon : conservé, jamais supprimé. */
    public ContratClientDto abandonner(String id) {
        ContratClient enregistre = executeur.executer(() -> {
            ContratClient c = charger(id);
            exigerStatut(c, StatutContrat.BROUILLON, "abandonné");
            Map<String, Object> avant = instantane(c);
            LocalDateTime maintenant = LocalDateTime.now(clock);
            c.getPiece().setAbandon(Abandon.builder().par(auteurCourant()).le(maintenant).build());
            c.setStatut(StatutContrat.ABANDONNE);
            c.setUpdatedAt(maintenant);
            ContratClient sauve = repository.save(c);
            traceur.tracer(TypesEvenement.PIECE_ABANDONNEE, ActionAudit.ABANDON, avant, sauve,
                    sauve.getStatut().name(), null, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Copie des champs saisis ; client et sites lus par identifiant, instantanés écrits ici. */
    private void appliquer(ContratClientDto dto, ContratClient c) {
        Client client = clients.chargerActif(dto.getClientId());
        c.setClientId(client.getId());
        c.setClientCode(client.getCode());
        c.setClientRaisonSociale(client.getRaisonSociale());
        c.setSites(sites(dto.getSites(), client.getId()));
        c.setPrestations(RegleTiers.vide(dto.getPrestations()));
        c.setMontantMensuelHt(positif(dto.getMontantMensuelHt(), "Montant mensuel HT"));
        c.setDateDebut(dto.getDateDebut());
        c.setDureeMois(positifEntier(dto.getDureeMois(), "Durée"));
        c.setReconductionTacite(dto.isReconductionTacite());
        c.setPreavisJours(positifEntier(dto.getPreavisJours(), "Préavis"));
        c.setClauseRevision(RegleTiers.vide(dto.getClauseRevision()));
        c.setDelaiPaiementJours(positifEntier(dto.getDelaiPaiementJours(), "Délai de paiement"));
        c.setPenaliteRetard(RegleTiers.vide(dto.getPenaliteRetard()));
        c.setVolumeHeuresMensuel(positifEntier(dto.getVolumeHeuresMensuel(), "Volume d'heures"));
    }

    /**
     * Sites du contrat : existants, dans le périmètre du compte (400 sinon, sans révéler un site hors
     * périmètre), sans doublon, et rattachés au même client quand leur client est déjà connu.
     */
    private List<SiteContrat> sites(List<SiteContratDto> demandes, String clientId) {
        List<SiteContrat> resultat = new ArrayList<>();
        if (demandes == null) {
            return resultat;
        }
        Set<String> vus = new HashSet<>();
        for (SiteContratDto d : demandes) {
            if (d == null || d.getSiteId() == null || d.getSiteId().isBlank()) {
                continue;
            }
            if (!vus.add(d.getSiteId())) {
                throw new IllegalArgumentException("Site présent deux fois dans le contrat");
            }
            SiteClient site = perimetre.siteVisible(d.getSiteId())
                    ? mongoTemplate.findById(d.getSiteId(), SiteClient.class) : null;
            if (site == null) {
                throw new IllegalArgumentException("Site inconnu : " + d.getSiteId());
            }
            if (site.getClientId() != null && !site.getClientId().equals(clientId)) {
                throw new IllegalArgumentException("Le site " + site.getCode() + " appartient à un autre client");
            }
            resultat.add(SiteContrat.builder().siteId(site.getId()).siteNom(site.getNom())
                    .effectifPrevu(positifEntier(d.getEffectifPrevu(), "Effectif prévu")).build());
        }
        return resultat;
    }

    private static Long positif(Long valeur, String champ) {
        if (valeur != null && valeur < 0) {
            throw new IllegalArgumentException(champ + " : valeur négative");
        }
        return valeur;
    }

    private static Integer positifEntier(Integer valeur, String champ) {
        if (valeur != null && valeur < 0) {
            throw new IllegalArgumentException(champ + " : valeur négative");
        }
        return valeur;
    }

    private static void exigerStatut(ContratClient c, StatutContrat attendu, String action) {
        if (c.getStatut() != attendu) {
            throw new TransitionInterditeException("Contrat " + c.libelleNumero() + " au statut " + c.getStatut()
                    + " : il ne peut pas être " + action);
        }
    }

    private static void verifierVersion(ContratClientDto dto, ContratClient c) {
        if (dto.getVersion() != null && !Objects.equals(dto.getVersion(), c.getVersion())) {
            throw new OptimisticLockingFailureException("Le contrat a été modifié entre-temps : rechargez la fiche");
        }
    }

    /** Contrat visible par le compte, sinon 404 (pas de fuite d'un contrat hors périmètre). */
    private ContratClient charger(String id) {
        ContratClient c = repository.findById(id).orElse(null);
        if (c == null || !visible(c)) {
            throw new ResourceNotFoundException("Contrat introuvable : " + id);
        }
        return c;
    }

    private boolean visible(ContratClient c) {
        if (!perimetre.restreint() || c.getSites() == null || c.getSites().isEmpty()) {
            return true;
        }
        return c.getSites().stream().anyMatch(s -> perimetre.siteVisible(s.getSiteId()));
    }

    private AuteurInstantane auteurCourant() {
        return AuteurInstantane.builder().compteId(currentUser.currentUserId()).nom(currentUser.currentUserNom()).build();
    }

    private Map<String, Object> instantane(ContratClient c) {
        return objectMapper.convertValue(c, new TypeReference<Map<String, Object>>() {
        });
    }

    private ContratClientDto enDto(ContratClient c) {
        PieceBase p = c.getPiece();
        return ContratClientDto.builder()
                .id(c.getId()).version(c.getVersion())
                .numero(p == null ? null : p.getNumero()).libelleNumero(c.libelleNumero()).statut(c.getStatut())
                .clientId(c.getClientId()).clientCode(c.getClientCode()).clientRaisonSociale(c.getClientRaisonSociale())
                .sites(c.getSites() == null ? new ArrayList<>() : c.getSites().stream()
                        .map(s -> SiteContratDto.builder().siteId(s.getSiteId()).siteNom(s.getSiteNom())
                                .effectifPrevu(s.getEffectifPrevu()).build()).toList())
                .prestations(c.getPrestations()).montantMensuelHt(c.getMontantMensuelHt()).dateDebut(c.getDateDebut())
                .dureeMois(c.getDureeMois()).reconductionTacite(c.isReconductionTacite())
                .preavisJours(c.getPreavisJours()).clauseRevision(c.getClauseRevision())
                .delaiPaiementJours(c.getDelaiPaiementJours()).penaliteRetard(c.getPenaliteRetard())
                .volumeHeuresMensuel(c.getVolumeHeuresMensuel())
                .dateFin(c.getDateFin()).motifFin(c.getMotifFin())
                .motifAnnulation(p == null || p.getAnnulation() == null ? null : p.getAnnulation().getMotif())
                .creeParNom(p == null || p.getCreePar() == null ? null : p.getCreePar().getNom())
                .creeLe(p == null ? null : p.getCreeLe())
                .valideParNom(p == null || p.getValideePar() == null ? null : p.getValideePar().getNom())
                .valideLe(p == null ? null : p.getValideeLe())
                .build();
    }
}
