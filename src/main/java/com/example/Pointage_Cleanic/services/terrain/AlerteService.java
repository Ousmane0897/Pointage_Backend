package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.Dto.terrain.AlerteTerrainDto;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.services.evenements.EvenementPublisher;
import com.example.Pointage_Cleanic.services.evenements.TypesEvenement;
import com.example.Pointage_Cleanic.Dto.terrain.ParametresEscaladeDto;
import com.example.Pointage_Cleanic.Dto.terrain.RecapitulatifQuotidien;
import com.example.Pointage_Cleanic.Enum.terrain.NiveauEscalade;
import com.example.Pointage_Cleanic.Enum.terrain.StatutAffectation;
import com.example.Pointage_Cleanic.Enum.terrain.StatutAlerte;
import com.example.Pointage_Cleanic.Enum.terrain.TypeAlerteTerrain;
import com.example.Pointage_Cleanic.Mapper.terrain.AlerteTerrainMapper;
import com.example.Pointage_Cleanic.entities.terrain.AffectationAgent;
import com.example.Pointage_Cleanic.entities.terrain.AlerteTerrain;
import com.example.Pointage_Cleanic.entities.terrain.EscaladeEntry;
import com.example.Pointage_Cleanic.entities.terrain.ParametresEscalade;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.terrain.AffectationAgentRepository;
import com.example.Pointage_Cleanic.repositories.terrain.AlerteTerrainRepository;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Escalade;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.util.PageResponse;
import com.example.Pointage_Cleanic.services.comptes.IdentiteComptes;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Alertes Terrain. Depuis 1k (D14), chaque création, escalade ou résolution est enregistrée avec son
 * événement ({@code ALERTE_TERRAIN_*}) dans une transaction ; la diffusion
 * {@code /topic/alertes-terrain} et la notification persistée du compte destinataire partent des
 * consommateurs ({@code AlertesTerrainDiffusionConsommateur}, {@code AlertesTerrainNotificationsConsommateur}).
 */
@Service
@RequiredArgsConstructor
public class AlerteService {

    public static final String AGREGAT = "ALERTE_TERRAIN";
    public static final String DESTINATAIRE = "destinataireId";
    public static final String NIVEAU = "niveau";
    public static final String TITRE = "titre";
    public static final String MESSAGE = "message";

    private final AlerteTerrainRepository repository;
    private final ParametreService parametres;
    private final AffectationAgentRepository affectationRepository;
    private final AlerteTerrainMapper mapper;
    private final CurrentUserProvider currentUser;
    private final EvenementPublisher publisher;
    private final ExecuteurTransactionnel executeur;
    private final CompteRepository compteRepository;
    private final MongoTemplate mongoTemplate;
    private final IdentiteComptes identiteComptes;

    // ───────────────────────── Lecture ─────────────────────────

    public PageResponse<AlerteTerrainDto> list(int page, int size, LocalDate dateDebut, LocalDate dateFin,
                                               TypeAlerteTerrain type, StatutAlerte statut,
                                               NiveauEscalade niveauActuel, String employeId, String siteId) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("dateDetection").descending());
        Query query = new Query().with(pageable);
        if (dateDebut != null) {
            query.addCriteria(Criteria.where("dateEvenement").gte(dateDebut.atStartOfDay()));
        }
        if (dateFin != null) {
            query.addCriteria(Criteria.where("dateEvenement").lte(dateFin.atTime(LocalTime.MAX)));
        }
        if (type != null) query.addCriteria(Criteria.where("type").is(type));
        if (statut != null) query.addCriteria(Criteria.where("statut").is(statut));
        if (niveauActuel != null) query.addCriteria(Criteria.where("niveauActuel").is(niveauActuel));
        if (employeId != null && !employeId.isBlank()) query.addCriteria(Criteria.where("employeId").is(employeId));
        if (siteId != null && !siteId.isBlank()) query.addCriteria(Criteria.where("siteId").is(siteId));

        List<AlerteTerrain> results = mongoTemplate.find(query, AlerteTerrain.class);
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), AlerteTerrain.class);
        return new PageResponse<>(results.stream().map(mapper::toDto).toList(), total);
    }

    public List<AlerteTerrainDto> courantes() {
        return repository.findByStatutIn(
                        List.of(StatutAlerte.OUVERTE, StatutAlerte.NOTIFIEE, StatutAlerte.ESCALADEE))
                .stream().map(mapper::toDto).toList();
    }

    public AlerteTerrainDto getById(String id) {
        return mapper.toDto(loadOrThrow(id));
    }

    public AlerteTerrain loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alerte introuvable : " + id));
    }

    // ───────────────────────── Résolution ─────────────────────────

    public AlerteTerrainDto traiter(String id, String commentaire) {
        AlerteTerrain a = loadOrThrow(id);
        a.setStatut(StatutAlerte.TRAITEE);
        a.setCommentaire(commentaire);
        a.setResoluParId(currentUser.currentUserId());
        a.setResoluParNom(currentUser.currentUserNom());
        a.setDateResolution(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        return mapper.toDto(resoudre(a, "Alerte traitée"));
    }

    public AlerteTerrainDto justifier(String id, String motif) {
        AlerteTerrain a = loadOrThrow(id);
        a.setStatut(StatutAlerte.JUSTIFIEE);
        a.setCommentaire(motif);
        a.setResoluParId(currentUser.currentUserId());
        a.setResoluParNom(currentUser.currentUserNom());
        a.setDateResolution(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        return mapper.toDto(resoudre(a, "Alerte justifiée"));
    }

    public AlerteTerrainDto escalader(String id, String motif) {
        AlerteTerrain a = loadOrThrow(id);
        return mapper.toDto(escaladeAuNiveauSuivant(a, motif));
    }

    // ───────────────────────── Création (pointage / job) ─────────────────────────

    public AlerteTerrain creerAlerte(TypeAlerteTerrain type, String employeId, String employeMatricule,
                                     String employeNom, String siteId, String siteNom,
                                     String affectationId, String pointageId, LocalDateTime dateEvenement) {
        ParametresEscalade params = parametresA(parametres.aujourdhui());
        String destinataireId = premier(params.getSuperviseursIds());
        LocalDateTime now = LocalDateTime.now();

        AlerteTerrain alerte = AlerteTerrain.builder()
                .type(type)
                .niveauActuel(NiveauEscalade.SUPERVISEUR)
                .statut(StatutAlerte.OUVERTE)
                .employeId(employeId)
                .employeMatricule(employeMatricule)
                .employeNom(employeNom)
                .siteId(siteId)
                .siteNom(siteNom)
                .affectationId(affectationId)
                .pointageId(pointageId)
                .dateEvenement(dateEvenement)
                .dateDetection(now)
                .destinataireActuelId(destinataireId)
                .destinataireActuelNom(resoudreNom(destinataireId))
                .createdAt(now)
                .updatedAt(now)
                .build();
        alerte.getHistoriqueEscalade().add(EscaladeEntry.builder()
                .niveau(NiveauEscalade.SUPERVISEUR)
                .destinataireId(destinataireId)
                .destinataireNom(resoudreNom(destinataireId))
                .dateEscalade(now)
                .motif("Création de l'alerte")
                .build());

        return enregistrer(alerte, TypesEvenement.ALERTE_TERRAIN_OUVERTE, destinataireId, NiveauEscalade.SUPERVISEUR,
                "Nouvelle alerte : " + type, employeNom + " — " + (siteNom == null ? "" : siteNom));
    }

    /** Escalade l'alerte au niveau supérieur et l'enregistre avec son événement (1k). */
    public AlerteTerrain escaladeAuNiveauSuivant(AlerteTerrain a, String motif) {
        NiveauEscalade suivant = niveauSuivant(a.getNiveauActuel());
        ParametresEscalade params = parametresA(parametres.aujourdhui());
        String destinataireId = destinatairePourNiveau(params, suivant);
        LocalDateTime now = LocalDateTime.now();

        a.setNiveauActuel(suivant);
        a.setStatut(StatutAlerte.ESCALADEE);
        a.setDestinataireActuelId(destinataireId);
        a.setDestinataireActuelNom(resoudreNom(destinataireId));
        a.getHistoriqueEscalade().add(EscaladeEntry.builder()
                .niveau(suivant)
                .destinataireId(destinataireId)
                .destinataireNom(resoudreNom(destinataireId))
                .dateEscalade(now)
                .motif(motif)
                .build());
        a.setUpdatedAt(now);

        return enregistrer(a, TypesEvenement.ALERTE_TERRAIN_ESCALADEE, destinataireId, suivant,
                "Alerte escaladée : " + a.getType(), a.getEmployeNom() + " — niveau " + suivant);
    }

    // ───────────────────────── Récapitulatif ─────────────────────────

    public RecapitulatifQuotidien recapQuotidien(LocalDate date) {
        LocalDate jour = date == null ? LocalDate.now() : date;
        LocalDateTime debut = jour.atStartOfDay();
        LocalDateTime fin = jour.atTime(LocalTime.MAX);

        List<AlerteTerrain> alertes = repository.findByDateEvenementBetween(debut, fin);
        List<AffectationAgent> affectations = affectationRepository
                .findByStatutInAndDateFinGreaterThanEqualAndDateDebutLessThanEqual(
                        List.of(StatutAffectation.PLANIFIEE, StatutAffectation.EN_COURS, StatutAffectation.EFFECTUEE),
                        debut, fin);

        int nbAgents = (int) affectations.stream().map(AffectationAgent::getEmployeId).distinct().count();

        return RecapitulatifQuotidien.builder()
                .date(jour)
                .nbAgentsExploitation(nbAgents)
                .nbAffectations(affectations.size())
                .nbRetards((int) alertes.stream().filter(a -> a.getType() == TypeAlerteTerrain.RETARD).count())
                .nbAbsences((int) alertes.stream().filter(a -> a.getType() == TypeAlerteTerrain.ABSENCE).count())
                .nbPointagesHorsZone((int) alertes.stream()
                        .filter(a -> a.getType() == TypeAlerteTerrain.POINTAGE_HORS_ZONE).count())
                .alertes(alertes.stream().map(mapper::toDto).collect(Collectors.toList()))
                .build();
    }

    // ───────────────────────── Paramètres (datés, lot 1 / 1c) ─────────────────────────

    public static final List<String> CLES = List.of(Escalade.DELAI_RETARD, Escalade.DELAI_ABSENCE,
            Escalade.DELAI_NIVEAU_1, Escalade.DELAI_NIVEAU_2, Escalade.DESTINATAIRES);

    /** Paramètres en vigueur à {@code date} (aujourd'hui par défaut), avec la prochaine date programmée. */
    public ParametresEscaladeDto getParametres(LocalDate date) {
        LocalDate jour = date != null ? date : parametres.aujourdhui();
        ParametresEscaladeDto dto = mapper.toDto(parametresA(jour));
        dto.setDateEffet(jour);
        dto.setProchaineDateEffet(parametres.prochaineDateEffet(CLES, jour));
        return dto;
    }

    /**
     * Nouvelle version datée (aujourd'hui au plus tôt) des seuls champs renseignés, avec un motif ;
     * les trois listes de destinataires forment une seule valeur (une liste absente garde la
     * précédente). Réservée au super-admin par le contrôleur.
     */
    public ParametresEscaladeDto programmer(ParametresEscaladeDto dto) {
        LocalDate dateEffet = dto.getDateEffet() != null ? dto.getDateEffet() : parametres.aujourdhui();
        Map<String, Object> valeurs = new LinkedHashMap<>();
        if (dto.getDelaiRetardMinutes() != null) valeurs.put(Escalade.DELAI_RETARD, dto.getDelaiRetardMinutes());
        if (dto.getDelaiAbsenceMinutes() != null) valeurs.put(Escalade.DELAI_ABSENCE, dto.getDelaiAbsenceMinutes());
        if (dto.getDelaiEscaladeNiveau1Minutes() != null) valeurs.put(Escalade.DELAI_NIVEAU_1, dto.getDelaiEscaladeNiveau1Minutes());
        if (dto.getDelaiEscaladeNiveau2Minutes() != null) valeurs.put(Escalade.DELAI_NIVEAU_2, dto.getDelaiEscaladeNiveau2Minutes());
        if (dto.getSuperviseursIds() != null || dto.getResponsablesOperationnelsIds() != null
                || dto.getDirectionGeneraleIds() != null) {
            ParametresEscalade actuels = parametresA(dateEffet);
            valeurs.put(Escalade.DESTINATAIRES, destinataires(
                    dto.getSuperviseursIds() != null ? dto.getSuperviseursIds() : actuels.getSuperviseursIds(),
                    dto.getResponsablesOperationnelsIds() != null ? dto.getResponsablesOperationnelsIds()
                            : actuels.getResponsablesOperationnelsIds(),
                    dto.getDirectionGeneraleIds() != null ? dto.getDirectionGeneraleIds() : actuels.getDirectionGeneraleIds()));
        }
        parametres.programmerLot(valeurs, dateEffet, dto.getMotif());
        return getParametres(dateEffet);
    }

    /** Paramètres d'escalade en vigueur à {@code date} (objet de calcul, non persisté). */
    public ParametresEscalade parametresA(LocalDate date) {
        Map<?, ?> dest = parametres.objetA(Escalade.DESTINATAIRES, date, Map.class);
        return ParametresEscalade.builder()
                .delaiRetardMinutes((int) parametres.entierA(Escalade.DELAI_RETARD, date))
                .delaiAbsenceMinutes((int) parametres.entierA(Escalade.DELAI_ABSENCE, date))
                .delaiEscaladeNiveau1Minutes((int) parametres.entierA(Escalade.DELAI_NIVEAU_1, date))
                .delaiEscaladeNiveau2Minutes((int) parametres.entierA(Escalade.DELAI_NIVEAU_2, date))
                .superviseursIds(ids(dest, "superviseursIds"))
                .responsablesOperationnelsIds(ids(dest, "responsablesOperationnelsIds"))
                .directionGeneraleIds(ids(dest, "directionGeneraleIds"))
                .build();
    }

    /** Valeur du paramètre {@code terrain.escalade.destinataires}. */
    public static Map<String, Object> destinataires(List<String> superviseurs, List<String> responsables,
                                                    List<String> direction) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("superviseursIds", superviseurs == null ? List.of() : List.copyOf(superviseurs));
        m.put("responsablesOperationnelsIds", responsables == null ? List.of() : List.copyOf(responsables));
        m.put("directionGeneraleIds", direction == null ? List.of() : List.copyOf(direction));
        return m;
    }

    private static List<String> ids(Map<?, ?> dest, String niveau) {
        Object v = dest == null ? null : dest.get(niveau);
        return v instanceof List<?> l ? l.stream().map(String::valueOf).collect(Collectors.toList())
                : new ArrayList<>();
    }

    // ───────────────────────── Helpers ─────────────────────────

    private AlerteTerrain resoudre(AlerteTerrain a, String titre) {
        return enregistrer(a, TypesEvenement.ALERTE_TERRAIN_RESOLUE, a.getDestinataireActuelId(), a.getNiveauActuel(),
                titre, a.getEmployeNom() + " — " + a.getType());
    }

    /** L'alerte et son événement, ensemble ou pas du tout (lot 1 / 1k, D14). */
    private AlerteTerrain enregistrer(AlerteTerrain a, String type, String destinataireId, NiveauEscalade niveau,
                                      String titre, String message) {
        return executeur.executer(() -> {
            AlerteTerrain saved = repository.save(a);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put(DESTINATAIRE, destinataireId);
            payload.put(NIVEAU, niveau == null ? null : niveau.name());
            payload.put(TITRE, titre);
            payload.put(MESSAGE, message);
            publisher.publier(type, AGREGAT, saved.getId(), saved.getSiteId(), payload);
            return saved;
        });
    }

    private NiveauEscalade niveauSuivant(NiveauEscalade courant) {
        return switch (courant) {
            case SUPERVISEUR -> NiveauEscalade.RESPONSABLE_OPERATIONNEL;
            case RESPONSABLE_OPERATIONNEL -> NiveauEscalade.DIRECTION_GENERALE;
            case DIRECTION_GENERALE -> NiveauEscalade.DIRECTION_GENERALE;
        };
    }

    private String destinatairePourNiveau(ParametresEscalade p, NiveauEscalade niveau) {
        return switch (niveau) {
            case SUPERVISEUR -> premier(p.getSuperviseursIds());
            case RESPONSABLE_OPERATIONNEL -> premier(p.getResponsablesOperationnelsIds());
            case DIRECTION_GENERALE -> premier(p.getDirectionGeneraleIds());
        };
    }

    private String premier(List<String> ids) {
        return (ids == null || ids.isEmpty()) ? null : ids.get(0);
    }

    private String resoudreNom(String compteId) {
        if (compteId == null) return null;
        return compteRepository.findById(compteId)
                .map(c -> identiteComptes.de(c).nomComplet())
                .orElse(null);
    }
}