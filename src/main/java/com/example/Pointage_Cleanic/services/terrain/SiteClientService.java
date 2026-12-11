package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Dto.terrain.SiteClientDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.Enum.terrain.FrequencePassage;
import com.example.Pointage_Cleanic.Mapper.terrain.SiteClientMapper;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.TerrainConflitException;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class SiteClientService {

    private final SiteClientRepository repository;
    private final SiteClientMapper mapper;
    private final MongoTemplate mongoTemplate;
    private final com.example.Pointage_Cleanic.security.FiltrePerimetre perimetre;
    private final ParametreService parametres;
    private final DossierEmployeRepository dossiers;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journalAudit;

    static final String OBJET = "SITE_CLIENT";
    static final int MOTIF_MINIMUM = 10;

    public PageResponse<SiteClientDto> list(int page, int size, String q, String ville,
                                            FrequencePassage frequencePassage, Boolean actif) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("nom").ascending());
        Query query = new Query().with(pageable);

        if (q != null && !q.isBlank()) {
            String regex = ".*" + Pattern.quote(q) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("code").regex(regex, "i"),
                    Criteria.where("nom").regex(regex, "i"),
                    Criteria.where("raisonSociale").regex(regex, "i")
            ));
        }
        if (ville != null && !ville.isBlank()) {
            query.addCriteria(Criteria.where("ville").regex(".*" + Pattern.quote(ville) + ".*", "i"));
        }
        if (frequencePassage != null) {
            query.addCriteria(Criteria.where("frequencePassage").is(frequencePassage));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        // Périmètre du compte (lot 1 / 1g, D9) : vide = tous les sites.
        perimetre.critereSites().ifPresent(query::addCriteria);

        List<SiteClient> results = mongoTemplate.find(query, SiteClient.class);
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), SiteClient.class);
        List<SiteClientDto> content = results.stream().map(mapper::toDto).toList();
        return new PageResponse<>(content, total);
    }

    public List<SiteClientDto> listActifs() {
        return repository.findByActifTrue().stream()
                .filter(s -> perimetre.siteVisible(s.getId()))
                .map(mapper::toDto).toList();
    }

    public SiteClientDto getById(String id) {
        if (!perimetre.siteVisible(id)) {
            throw new ResourceNotFoundException("Site introuvable : " + id);
        }
        return mapper.toDto(loadOrThrow(id));
    }

    public SiteClientDto create(SiteClientDto dto, MultipartFile cahierDesCharges) throws IOException {
        if (dto.getCode() != null && repository.existsByCode(dto.getCode())) {
            throw new TerrainConflitException("Code site déjà utilisé : " + dto.getCode());
        }
        SiteClient entity = mapper.toEntity(dto);
        entity.setId(null);
        controlerReferences(entity);
        appliquerFichier(entity, cahierDesCharges);
        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return mapper.toDto(repository.save(entity));
    }

    public SiteClientDto update(String id, SiteClientDto dto, MultipartFile cahierDesCharges) throws IOException {
        SiteClient entity = loadOrThrow(id);
        if (dto.getCode() != null && !dto.getCode().equals(entity.getCode())
                && repository.existsByCode(dto.getCode())) {
            throw new TerrainConflitException("Code site déjà utilisé : " + dto.getCode());
        }
        mapper.updateEntityFromDto(dto, entity);
        controlerReferences(entity);
        appliquerFichier(entity, cahierDesCharges);
        entity.setUpdatedAt(LocalDateTime.now());
        return mapper.toDto(repository.save(entity));
    }

    /**
     * Un site ne se supprime pas (lot 1 / 1d) : il se désactive, avec un motif d'au moins
     * {@value #MOTIF_MINIMUM} caractères, tracé au journal d'audit. Sans effet sur un site déjà inactif.
     */
    public SiteClientDto desactiver(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        SiteClient site = executeur.executer(() -> {
            SiteClient entity = loadOrThrow(id);
            if (!entity.isActif()) {
                return entity;
            }
            SiteClient avant = entity.toBuilder().build();
            entity.setActif(false);
            entity.setMotifDesactivation(m);
            entity.setUpdatedAt(LocalDateTime.now());
            SiteClient enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET, id, entity.getCode(), avant, enregistre, m);
            return enregistre;
        });
        return mapper.toDto(site);
    }

    /** Réactive un site : les règles datées (client, contrat en cours) s'appliquent à nouveau. */
    public SiteClientDto reactiver(String id) {
        SiteClient site = executeur.executer(() -> {
            SiteClient entity = loadOrThrow(id);
            if (entity.isActif()) {
                return entity;
            }
            SiteClient avant = entity.toBuilder().build();
            entity.setActif(true);
            controlerReferences(entity);
            entity.setMotifDesactivation(null);
            entity.setUpdatedAt(LocalDateTime.now());
            SiteClient enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, entity.getCode(), avant, enregistre, "réactivation");
            return enregistre;
        });
        return mapper.toDto(site);
    }

    /**
     * Règles de la fiche site (D8, CDC §6.1), lues à la date du jour : client obligatoire et contrat
     * en cours pour un site actif, chacune derrière son paramètre daté (fausses jusqu'à 1f) ;
     * superviseur = une fiche du Personnel existante. L'existence du client et du contrat sera
     * contrôlée en 1f, quand leurs référentiels existeront.
     */
    private void controlerReferences(SiteClient site) {
        java.time.LocalDate aujourdhui = parametres.aujourdhui();
        if (parametres.booleenA(DefinitionsParametres.Site.CLIENT_OBLIGATOIRE, aujourdhui) && vide(site.getClientId())) {
            throw new IllegalArgumentException("Client obligatoire : un site est rattaché à un client (CDC §6.1)");
        }
        if (site.isActif() && vide(site.getContratClientId())
                && parametres.booleenA(DefinitionsParametres.Site.CONTRAT_OBLIGATOIRE, aujourdhui)) {
            throw new IllegalArgumentException(
                    "Contrat obligatoire : un site actif est rattaché à un contrat client en cours (CDC §6.1)");
        }
        if (!vide(site.getSuperviseurId()) && !dossiers.existsById(site.getSuperviseurId())) {
            throw new IllegalArgumentException("Superviseur inconnu : fiche du Personnel " + site.getSuperviseurId());
        }
    }

    private static boolean vide(String v) {
        return v == null || v.isBlank();
    }

    public SiteClient getCahierCharges(String id) {
        SiteClient entity = loadOrThrow(id);
        if (entity.getCahierDesChargesFichier() == null) {
            throw new ResourceNotFoundException("Aucun cahier des charges pour le site : " + id);
        }
        return entity;
    }

    public SiteClient loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Site introuvable : " + id));
    }

    private void appliquerFichier(SiteClient entity, MultipartFile cahierDesCharges) throws IOException {
        if (cahierDesCharges != null && !cahierDesCharges.isEmpty()) {
            entity.setCahierDesChargesFichier(cahierDesCharges.getBytes());
            entity.setCahierDesChargesNomFichier(cahierDesCharges.getOriginalFilename());
            entity.setCahierDesChargesMimeType(cahierDesCharges.getContentType());
        }
    }
}