package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import com.example.Pointage_Cleanic.Dto.terrain.SiteClientDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielClientLecture;
import com.example.Pointage_Cleanic.Enum.commercial.StatutContrat;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import com.example.Pointage_Cleanic.Enum.terrain.FrequencePassage;
import com.example.Pointage_Cleanic.Mapper.terrain.SiteClientMapper;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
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
    private final ReferentielClientLecture clients;
    private final FichierService fichiers;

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
        controlerReferences(entity, null, null);
        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setId(new org.bson.types.ObjectId().toHexString());
        return mapper.toDto(enregistrer(entity, fichiers.changement(cahierDesCharges, false, CategorieFichier.CAHIER_DES_CHARGES)));
    }

    public SiteClientDto update(String id, SiteClientDto dto, MultipartFile cahierDesCharges) throws IOException {
        SiteClient entity = loadOrThrow(id);
        if (dto.getCode() != null && !dto.getCode().equals(entity.getCode())
                && repository.existsByCode(dto.getCode())) {
            throw new TerrainConflitException("Code site déjà utilisé : " + dto.getCode());
        }
        String clientAvant = entity.getClientId();
        String contratAvant = entity.getContratClientId();
        mapper.updateEntityFromDto(dto, entity);
        controlerReferences(entity, clientAvant, contratAvant);
        entity.setUpdatedAt(LocalDateTime.now());
        return mapper.toDto(enregistrer(entity, fichiers.changement(cahierDesCharges, false, CategorieFichier.CAHIER_DES_CHARGES)));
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
            controlerReferences(entity, entity.getClientId(), null);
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
     * superviseur = une fiche du Personnel existante.
     *
     * <p>Client et contrat (1f, D8) : lus par identifiant ; la raison sociale du site est recopiée
     * de la fiche client par le serveur. Un site actif exige un client actif ; un contrat appartient
     * au client du site et le liste ({@code SITE_HORS_CONTRAT} sinon) ; il doit être en cours quand
     * il est posé sur un site actif (nouveau contrat, réactivation). Un contrat déjà posé qui se
     * termine ne bloque pas la fiche. À la création, aucun contrat : il se pose une fois le site
     * créé et listé dans le contrat (consigne du 17/12).
     */
    private void controlerReferences(SiteClient site, String clientAvant, String contratAvant) {
        java.time.LocalDate aujourdhui = parametres.aujourdhui();
        site.setClientId(vide(site.getClientId()) ? null : site.getClientId().strip());
        site.setContratClientId(vide(site.getContratClientId()) ? null : site.getContratClientId().strip());
        appliquerClient(site, clientAvant);
        controlerContrat(site, contratAvant);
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

    private void appliquerClient(SiteClient site, String clientAvant) {
        if (site.getClientId() == null) {
            if (clientAvant != null) {
                site.setRaisonSociale(null);
            }
            return;
        }
        Client client = site.isActif() || !site.getClientId().equals(clientAvant)
                ? clients.chargerActif(site.getClientId())
                : clients.charger(site.getClientId());
        String ancienne = site.getRaisonSociale();
        if (clientAvant == null && site.getRaisonSocialeOrigine() == null && !vide(ancienne)
                && !ancienne.strip().equals(client.getRaisonSociale())) {
            site.setRaisonSocialeOrigine(ancienne.strip());
        }
        site.setRaisonSociale(client.getRaisonSociale());
    }

    private void controlerContrat(SiteClient site, String contratAvant) {
        if (site.getContratClientId() == null) {
            return;
        }
        if (site.getId() == null) {
            throw new IllegalArgumentException(
                    "Le contrat client se pose après la création du site : le contrat doit d'abord lister ce site");
        }
        if (site.getClientId() == null) {
            throw new IllegalArgumentException("Contrat client sans client : choisir d'abord le client du site");
        }
        ContratClient contrat = clients.chargerContrat(site.getContratClientId());
        if (!site.getClientId().equals(contrat.getClientId())) {
            throw new IllegalArgumentException("Le contrat " + contrat.libelleNumero() + " n'est pas un contrat du client du site");
        }
        boolean liste = contrat.getSites() != null
                && contrat.getSites().stream().anyMatch(sc -> site.getId().equals(sc.getSiteId()));
        if (!liste) {
            throw ReferentielTiersException.siteHorsContrat(
                    "Le contrat " + contrat.libelleNumero() + " ne liste pas le site " + site.getCode());
        }
        boolean nouveau = !site.getContratClientId().equals(contratAvant);
        if (site.isActif() && nouveau && contrat.getStatut() != StatutContrat.EN_COURS) {
            throw new IllegalArgumentException("Le contrat " + contrat.libelleNumero() + " n'est pas en cours");
        }
    }

    private static boolean vide(String v) {
        return v == null || v.isBlank();
    }

    public SiteClient getCahierCharges(String id) {
        return loadOrThrow(id);
    }

    /** Cahier des charges (lot 1 / 1i : GridFS, ou octets d'avant la reprise 0055) ; vide sans fichier. */
    public java.util.Optional<FichierService.Contenu> contenuCahierCharges(SiteClient site) {
        return fichiers.place(site.getCahierDesChargesFichierId(), site.getCahierDesChargesFichier(),
                TypeProprietaireFichier.SITE_CLIENT, CategorieFichier.CAHIER_DES_CHARGES);
    }

    public SiteClient loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Site introuvable : " + id));
    }

    /** Site et cahier des charges en une transaction (lot 1 / 1i) ; contenu déjà dans GridFS. */
    private SiteClient enregistrer(SiteClient entity, FichierService.ChangementPlace cahier) {
        if (cahier.aucun()) {
            return repository.save(entity);
        }
        Long version = entity.getVersion();
        String ancien = entity.getCahierDesChargesFichierId();
        FichierService.ContenuPrepare reprise = fichiers.preparerReprise(entity.getCahierDesChargesFichier(),
                entity.getCahierDesChargesNomFichier(), entity.getCahierDesChargesMimeType(),
                TypeProprietaireFichier.SITE_CLIENT, entity.getId(), cahier);
        return executeur.executer(() -> {
            entity.setVersion(version);
            FichierService.PlaceAppliquee p = fichiers.appliquer(cahier, ancien, TypeProprietaireFichier.SITE_CLIENT,
                    entity.getId(), CategorieFichier.CAHIER_DES_CHARGES, "cahierDesChargesFichier", null);
            entity.setCahierDesChargesFichierId(p.fichierId());
            if (fichiers.reprendreEtVider(entity.getCahierDesChargesFichier(), reprise, p, ancien,
                    TypeProprietaireFichier.SITE_CLIENT, entity.getId(), CategorieFichier.CAHIER_DES_CHARGES,
                    "cahierDesChargesFichier", "Cahier des charges retiré depuis la fiche du site")) {
                entity.setCahierDesChargesFichier(null);
            }
            entity.setCahierDesChargesNomFichier(p.nomOriginal());
            entity.setCahierDesChargesMimeType(p.mimeType());
            return repository.save(entity);
        });
    }
}